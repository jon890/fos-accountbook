package com.bifos.accountbook.paymentmethod.application.service;

import com.bifos.accountbook.family.application.access.FamilyUuid;
import com.bifos.accountbook.family.application.access.FamilyValidationService;
import com.bifos.accountbook.family.application.access.UserUuid;
import com.bifos.accountbook.family.application.access.ValidateFamilyAccess;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.paymentmethod.application.dto.AddPaymentMethodResponse;
import com.bifos.accountbook.paymentmethod.application.dto.PaymentMethodRequest;
import com.bifos.accountbook.paymentmethod.application.dto.PaymentMethodResponse;
import com.bifos.accountbook.paymentmethod.application.dto.PlannedPaymentMethod;
import com.bifos.accountbook.paymentmethod.domain.entity.PaymentMethod;
import com.bifos.accountbook.paymentmethod.domain.repository.PaymentMethodRepository;
import com.bifos.accountbook.paymentmethod.domain.value.PaymentMethodName;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 가족이 함께 쓰는 결제수단 관리. 권한은 가족 구성원 누구나다.
 *
 * <p>쓰기는 가족 행을 먼저 잠근 뒤 결제수단을 잠금 조회로 읽는다. 그래서 같은 이름을 동시에 추가해도 하나만 생긴다. 쓰기의 격리 수준은 READ COMMITTED 다.
 * MySQL 의 기본값(REPEATABLE READ)에서는 잠금 조회가 색인의 빈 구간까지 잠가, 서로 다른 가족이 첫 결제수단을 동시에 추가하면 교착에 빠진다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PaymentMethodService {

  private final PaymentMethodRepository paymentMethodRepository;
  private final FamilyRepository familyRepository;
  private final FamilyValidationService familyValidationService;

  @ValidateFamilyAccess
  public List<PaymentMethodResponse> getPaymentMethods(
      @UserUuid CustomUuid userUuid, @FamilyUuid CustomUuid familyUuid) {
    return paymentMethodRepository.findAllActiveByFamilyUuid(familyUuid).stream()
        .map(PaymentMethodResponse::from)
        .toList();
  }

  /** 같은 이름의 활성 결제수단이 있으면 그것을, 지운 것만 있으면 마지막에 지운 것을 되살려 준다. 없을 때만 새로 만든다. */
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public AddPaymentMethodResponse addPaymentMethod(
      CustomUuid userUuid, CustomUuid familyUuid, PaymentMethodRequest request) {
    final PaymentMethodName name = PaymentMethodName.from(request.getName());
    lockFamily(userUuid, familyUuid);

    List<PaymentMethod> sameNames =
        paymentMethodRepository.lockAllByFamilyUuid(familyUuid).stream()
            .filter(item -> name.isSameAs(item.getName()))
            .toList();

    Optional<PaymentMethod> active = sameNames.stream().filter(PaymentMethod::isActive).findFirst();
    if (active.isPresent()) {
      return AddPaymentMethodResponse.from(active.get(), false);
    }

    Optional<PaymentMethod> lastDeleted =
        sameNames.stream()
            .max(
                Comparator.comparing(PaymentMethod::getUpdatedAt)
                    .thenComparing(PaymentMethod::getId));
    if (lastDeleted.isPresent()) {
      lastDeleted.get().restore(name);
      return AddPaymentMethodResponse.from(lastDeleted.get(), false);
    }

    PaymentMethod created =
        paymentMethodRepository.save(
            PaymentMethod.builder().familyUuid(familyUuid).name(name.value()).build());
    return AddPaymentMethodResponse.from(created, true);
  }

  /** 이름마다 {@link #addPaymentMethod} 를 차례로 불렀을 때의 결과를 저장하지 않고 준다. 권한은 부르는 쪽이 먼저 확인한다. */
  public Map<String, PlannedPaymentMethod> planPaymentMethods(
      CustomUuid familyUuid, Collection<String> names) {
    if (names.isEmpty()) {
      return Map.of();
    }
    List<PaymentMethod> stored = paymentMethodRepository.findAllWithDeletedByFamilyUuid(familyUuid);
    Map<String, PlannedPaymentMethod> planned = new LinkedHashMap<>();
    for (String raw : names) {
      planned.put(raw, plan(PaymentMethodName.from(raw), stored, planned.values()));
    }
    return planned;
  }

  private static PlannedPaymentMethod plan(
      PaymentMethodName name,
      List<PaymentMethod> stored,
      Collection<PlannedPaymentMethod> planned) {
    List<PaymentMethod> sameNames =
        stored.stream().filter(item -> name.isSameAs(item.getName())).toList();
    return sameNames.stream()
        .filter(PaymentMethod::isActive)
        .map(PaymentMethod::getName)
        .findFirst()
        .or(
            () ->
                planned.stream().map(PlannedPaymentMethod::name).filter(name::isSameAs).findFirst())
        .map(existing -> new PlannedPaymentMethod(existing, false))
        .orElseGet(() -> new PlannedPaymentMethod(name.value(), sameNames.isEmpty()));
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public PaymentMethodResponse renamePaymentMethod(
      CustomUuid userUuid,
      CustomUuid familyUuid,
      CustomUuid paymentMethodUuid,
      PaymentMethodRequest request) {
    final PaymentMethodName name = PaymentMethodName.from(request.getName());
    lockFamily(userUuid, familyUuid);

    PaymentMethod target = lockActive(familyUuid, paymentMethodUuid);
    boolean duplicated =
        paymentMethodRepository.lockAllByFamilyUuid(familyUuid).stream()
            .filter(PaymentMethod::isActive)
            .filter(item -> !item.getUuid().equals(target.getUuid()))
            .anyMatch(item -> name.isSameAs(item.getName()));
    if (duplicated) {
      throw new BusinessException(ErrorCode.PAYMENT_METHOD_NAME_DUPLICATED)
          .addParameter("name", name.value());
    }

    target.rename(name);
    return PaymentMethodResponse.from(target);
  }

  /** 상태만 바꾼다. 이 결제수단을 쓴 지출은 고치지 않는다. */
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public void deletePaymentMethod(
      CustomUuid userUuid, CustomUuid familyUuid, CustomUuid paymentMethodUuid) {
    lockFamily(userUuid, familyUuid);
    lockActive(familyUuid, paymentMethodUuid).delete();
  }

  /**
   * 지출이 새로 고른 결제수단이 가족의 활성 결제수단인지 잠금 조회로 확인하고 저장된 UUID 를 돌려준다. 호출하는 쪽은 가족 행을 먼저 잠근다.
   *
   * @throws BusinessException 없거나 지웠거나 다른 가족의 것이면 PAYMENT_METHOD_NOT_FOUND
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public CustomUuid requireActiveAfterFamilyLock(
      CustomUuid familyUuid, CustomUuid paymentMethodUuid) {
    return lockActive(familyUuid, paymentMethodUuid).getUuid();
  }

  /** 지출에 보여 줄 이름을 한 번에 읽는다. 지운 결제수단의 이름도 준다. */
  public Map<CustomUuid, String> findNames(
      CustomUuid familyUuid, Collection<CustomUuid> paymentMethodUuids) {
    if (paymentMethodUuids.isEmpty()) {
      return Map.of();
    }
    return paymentMethodRepository
        .findAllByFamilyUuidAndUuidIn(familyUuid, paymentMethodUuids)
        .stream()
        .collect(Collectors.toMap(PaymentMethod::getUuid, PaymentMethod::getName));
  }

  /** 가족 잠금은 트랜잭션의 첫 조회다. 권한이 없을 때와 가족이 없을 때의 오류는 카테고리 삭제와 같다. */
  private void lockFamily(CustomUuid userUuid, CustomUuid familyUuid) {
    var family = familyRepository.lockActiveByUuid(familyUuid);
    familyValidationService.validateFamilyAccess(userUuid, familyUuid);
    family.orElseThrow(
        () ->
            new BusinessException(ErrorCode.FAMILY_NOT_FOUND)
                .addParameter("familyUuid", familyUuid.getValue()));
  }

  private PaymentMethod lockActive(CustomUuid familyUuid, CustomUuid paymentMethodUuid) {
    return paymentMethodRepository
        .lockActiveByUuidAndFamilyUuid(paymentMethodUuid, familyUuid)
        .orElseThrow(
            () ->
                new BusinessException(ErrorCode.PAYMENT_METHOD_NOT_FOUND)
                    .addParameter("paymentMethodUuid", paymentMethodUuid.getValue()));
  }
}
