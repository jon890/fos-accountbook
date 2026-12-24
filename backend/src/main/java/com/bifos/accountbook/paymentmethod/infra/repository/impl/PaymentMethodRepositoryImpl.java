package com.bifos.accountbook.paymentmethod.infra.repository.impl;

import com.bifos.accountbook.paymentmethod.domain.entity.PaymentMethod;
import com.bifos.accountbook.paymentmethod.domain.repository.PaymentMethodRepository;
import com.bifos.accountbook.paymentmethod.infra.repository.jpa.PaymentMethodJpaRepository;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class PaymentMethodRepositoryImpl implements PaymentMethodRepository {

  private final PaymentMethodJpaRepository jpaRepository;

  @Override
  public PaymentMethod save(PaymentMethod paymentMethod) {
    return jpaRepository.save(paymentMethod);
  }

  @Override
  public List<PaymentMethod> findAllActiveByFamilyUuid(CustomUuid familyUuid) {
    return jpaRepository.findAllActiveByFamilyUuid(familyUuid);
  }

  @Override
  public List<PaymentMethod> findAllWithDeletedByFamilyUuid(CustomUuid familyUuid) {
    return jpaRepository.findAllByFamilyUuidOrderByIdAsc(familyUuid);
  }

  @Override
  public List<PaymentMethod> findAllByFamilyUuidAndUuidIn(
      CustomUuid familyUuid, Collection<CustomUuid> uuids) {
    return jpaRepository.findAllByFamilyUuidAndUuidIn(familyUuid, uuids);
  }

  @Override
  public List<PaymentMethod> lockAllByFamilyUuid(CustomUuid familyUuid) {
    return jpaRepository.lockAllByFamilyUuid(familyUuid);
  }

  @Override
  public Optional<PaymentMethod> lockActiveByUuidAndFamilyUuid(
      CustomUuid uuid, CustomUuid familyUuid) {
    return jpaRepository.lockActiveByUuidAndFamilyUuid(uuid, familyUuid);
  }
}
