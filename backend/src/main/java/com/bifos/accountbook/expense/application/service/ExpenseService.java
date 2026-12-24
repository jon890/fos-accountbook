package com.bifos.accountbook.expense.application.service;

import com.bifos.accountbook.category.application.service.CategoryService;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.expense.application.dto.CreateExpenseRequest;
import com.bifos.accountbook.expense.application.dto.ExpenseResponse;
import com.bifos.accountbook.expense.application.dto.ExpenseSearchRequest;
import com.bifos.accountbook.expense.application.dto.UpdateExpenseRequest;
import com.bifos.accountbook.expense.application.event.ExpenseCreatedEvent;
import com.bifos.accountbook.expense.application.event.ExpenseUpdatedEvent;
import com.bifos.accountbook.expense.domain.entity.Expense;
import com.bifos.accountbook.expense.domain.entity.ExpenseRevision;
import com.bifos.accountbook.expense.domain.repository.ExpenseRepository;
import com.bifos.accountbook.expense.domain.repository.ExpenseRevisionRepository;
import com.bifos.accountbook.family.application.access.FamilyUuid;
import com.bifos.accountbook.family.application.access.FamilyValidationService;
import com.bifos.accountbook.family.application.access.UserUuid;
import com.bifos.accountbook.family.application.access.ValidateFamilyAccess;
import com.bifos.accountbook.family.application.service.ExpenseHistoryClock;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.paymentmethod.application.service.PaymentMethodService;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.utils.BusinessTime;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.application.service.UserService;
import com.bifos.accountbook.user.domain.entity.User;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ExpenseService {

  private final ExpenseRepository expenseRepository;
  private final CategoryRepository categoryRepository;
  private final CategoryService categoryService; // 카테고리 검증
  private final PaymentMethodService paymentMethodService; // 결제수단 확인과 이름 조회
  private final FamilyRepository familyRepository; // 가족 행 잠금
  private final UserService userService; // 사용자 조회
  private final FamilyValidationService familyValidationService; // 가족 검증 로직
  private final ApplicationEventPublisher eventPublisher; // 이벤트 발행
  private final Clock clock;
  private final ExpenseRevisionRepository expenseRevisionRepository;
  private final ExpenseHistoryClock expenseHistoryClock; // 가족 잠금과 지출 이력 시각 (ADR-B31)

  /**
   * 특정 카테고리의 모든 지출을 가족의 기본 카테고리로 이동 CategoryService에서 카테고리 삭제 시 호출됨.
   *
   * <p>가족을 잠근 뒤 옮길 지출을 UUID 순으로 잠그고, 지출마다 옮기기 전 값을 남긴 다음 같은 시각을 수정 시각으로 쓴다 (ADR-B31).
   */
  @Transactional
  public void moveExpensesToDefaultCategory(CustomUuid familyUuid, CustomUuid oldCategoryUuid) {
    // 지출 기본 카테고리(미분류) 조회
    Category defaultCategory =
        categoryRepository
            .getDefaultCategoryByFamily(familyUuid, CategoryType.EXPENSE)
            .orElseThrow(() -> new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));

    LocalDateTime changedAt = expenseHistoryClock.beginWrite(familyUuid);
    List<Expense> moving = expenseRepository.lockAllByCategoryUuid(oldCategoryUuid);
    expenseRevisionRepository.saveAll(
        moving.stream().map(expense -> ExpenseRevision.before(expense, changedAt)).toList());

    // 지출 이동
    expenseRepository.moveExpenses(oldCategoryUuid, defaultCategory.getUuid(), changedAt);
    log.info(
        "Moved expenses from category {} to default category {}",
        oldCategoryUuid,
        defaultCategory.getUuid());
  }

  /** 지출 생성 */
  @Transactional
  public ExpenseResponse createExpense(
      CustomUuid userUuid, CustomUuid familyUuid, CreateExpenseRequest request) {
    CustomUuid categoryCustomUuid = CustomUuid.from(request.getCategoryUuid());
    final CustomUuid requestedPaymentMethod = toUuidOrNull(request.getPaymentMethodUuid());

    // 카테고리와 결제수단 삭제와 줄을 서도록 다른 조회보다 먼저 가족을 잠근다. 가족이 없을 때의 오류는 아래 검증이 정한다
    familyRepository.lockActiveByUuid(familyUuid);

    // 사용자 확인
    User user = userService.getUser(userUuid);

    // 권한 확인 + Family 엔티티 조회 (DB 조회 1번으로 최적화)
    var family = familyValidationService.validateAndGetFamily(userUuid, familyUuid);

    // 카테고리 확인 + 가족 소속 검증 (가족을 잠근 뒤 DB 에서 확인)
    categoryService.validateAndFindAfterFamilyLock(
        familyUuid, categoryCustomUuid, CategoryType.EXPENSE);

    CustomUuid paymentMethodUuid =
        requestedPaymentMethod != null
            ? paymentMethodService.requireActiveAfterFamilyLock(familyUuid, requestedPaymentMethod)
            : null;

    // 만든 시각을 정한다 (ADR-B31)
    expenseHistoryClock.beginWrite(familyUuid);

    Expense expense =
        Expense.builder()
            .family(family)
            .categoryUuid(categoryCustomUuid)
            .userUuid(user.getUuid())
            .paymentMethodUuid(paymentMethodUuid)
            .amount(request.getAmount())
            .description(request.getDescription())
            .date(
                request.getDate() != null
                    ? request.getDate()
                    : LocalDateTime.now(clock.withZone(BusinessTime.ZONE)))
            .build();

    // 예산 제외 플래그 설정
    if (request.getExcludeFromBudget() != null) {
      expense.setExcludeFromBudget(request.getExcludeFromBudget());
    }

    expense.updateRefund(request.getRefundAmount(), request.getRefundedOn(), businessToday());

    expense = expenseRepository.save(expense);

    // 이벤트 발행 - 예산 알림 체크를 트리거
    eventPublisher.publishEvent(
        new ExpenseCreatedEvent(
            expense.getUuid(),
            expense.getFamilyUuid(),
            expense.getUserUuid(),
            expense.getAmount(),
            expense.getDate()));

    return toResponse(expense);
  }

  /** 가족의 지출 목록 조회 (페이징) */
  public Page<ExpenseResponse> getFamilyExpenses(
      CustomUuid userUuid, CustomUuid familyUuid, int page, int size) {
    ExpenseSearchRequest searchRequest =
        ExpenseSearchRequest.builder().page(page).size(size).build();
    return getFamilyExpenses(userUuid, familyUuid, searchRequest);
  }

  /**
   * 가족의 지출 목록 조회 (페이징 + 필터링)
   *
   * <p>QueryDSL 동적 쿼리로 필터링을 처리합니다.
   */
  @ValidateFamilyAccess
  public Page<ExpenseResponse> getFamilyExpenses(
      @UserUuid CustomUuid userUuid,
      @FamilyUuid CustomUuid familyUuid,
      ExpenseSearchRequest searchRequest) {

    // 필터 파라미터 변환
    CustomUuid categoryUuid = null;
    if (searchRequest.getCategoryId() != null && !searchRequest.getCategoryId().isEmpty()) {
      categoryUuid = CustomUuid.from(searchRequest.getCategoryId());
    }

    CustomUuid paymentMethodUuid = null;
    if (searchRequest.getPaymentMethodId() != null
        && !searchRequest.getPaymentMethodId().isEmpty()) {
      paymentMethodUuid = CustomUuid.from(searchRequest.getPaymentMethodId());
    }

    LocalDateTime startDateTime = null;
    if (searchRequest.getStartDate() != null && !searchRequest.getStartDate().isEmpty()) {
      try {
        startDateTime = LocalDateTime.parse(searchRequest.getStartDate() + "T00:00:00");
      } catch (Exception e) {
        log.warn("Invalid startDate format: {}", searchRequest.getStartDate());
      }
    }

    // 종료일 하루 전체를 담도록 다음 날 0시 미만으로 조회한다. 23:59:59 뒤 밀리초 기록도 포함된다.
    LocalDateTime endDateExclusive = null;
    if (searchRequest.getEndDate() != null && !searchRequest.getEndDate().isEmpty()) {
      try {
        endDateExclusive = LocalDate.parse(searchRequest.getEndDate()).plusDays(1).atStartOfDay();
      } catch (Exception e) {
        log.warn("Invalid endDate format: {}", searchRequest.getEndDate());
      }
    }

    // 페이징 설정
    Pageable pageable =
        PageRequest.of(
            searchRequest.getPage(),
            searchRequest.getSize(),
            Sort.by(Sort.Direction.DESC, "date", "id"));

    // QueryDSL이 null 조건을 자동으로 처리하므로 단일 메서드 호출
    Page<Expense> expenses =
        expenseRepository.findByFamilyUuidWithFilters(
            familyUuid, categoryUuid, paymentMethodUuid, startDateTime, endDateExclusive, pageable);

    // 결제수단 이름은 한 페이지의 UUID 를 모아 한 번에 읽는다
    Map<CustomUuid, String> paymentMethodNames =
        paymentMethodService.findNames(
            familyUuid,
            expenses.stream()
                .map(Expense::getPaymentMethodUuid)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet()));

    return expenses.map(expense -> toResponse(expense, paymentMethodNames));
  }

  /** 지출 상세 조회 */
  public ExpenseResponse getExpense(
      CustomUuid userUuid, CustomUuid familyUuid, CustomUuid expenseUuid) {
    Expense expense =
        expenseRepository
            .findActiveByUuid(expenseUuid)
            .orElseThrow(
                () ->
                    new BusinessException(ErrorCode.EXPENSE_NOT_FOUND)
                        .addParameter("expenseUuid", expenseUuid.getValue()));

    // URL familyUuid와 지출의 familyUuid 일치 여부 검증 (IDOR 방지)
    if (!expense.getFamilyUuid().equals(familyUuid)) {
      throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }

    // 권한 확인
    familyValidationService.validateFamilyAccess(userUuid, expense.getFamilyUuid());

    return toResponse(expense);
  }

  /** 지출 수정 */
  @Transactional
  public ExpenseResponse updateExpense(
      CustomUuid userUuid,
      CustomUuid familyUuid,
      CustomUuid expenseUuid,
      UpdateExpenseRequest request) {
    final CustomUuid requestedPaymentMethod = toUuidOrNull(request.getPaymentMethodUuid());
    if (requestedPaymentMethod != null && Boolean.TRUE.equals(request.getClearPaymentMethod())) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "결제수단을 고르면서 비울 수 없습니다");
    }

    Expense expense = lockExpenseForWrite(userUuid, familyUuid, expenseUuid);

    // 카테고리 변경 검증 + 가족 소속 검증 (가족을 잠근 뒤 DB 에서 확인)
    CustomUuid categoryCustomUuid = null;
    if (request.getCategoryUuid() != null) {
      categoryCustomUuid = CustomUuid.from(request.getCategoryUuid());
      categoryService.validateAndFindAfterFamilyLock(
          expense.getFamilyUuid(), categoryCustomUuid, CategoryType.EXPENSE);
    }

    final CustomUuid paymentMethodUuid =
        resolvePaymentMethod(expense, requestedPaymentMethod, request.getClearPaymentMethod());

    // 바꾸기 직전 값을 남긴다. 설명이나 결제수단만 고쳐도 남긴다 (ADR-B31)
    saveRevision(expense);

    // 예산 합계가 바뀌는 수정인지 판단하려고 바꾸기 전 값을 둔다
    BigDecimal oldAmount = expense.getAmount();
    BigDecimal oldRefundAmount = expense.getRefundAmount();
    LocalDateTime oldDate = expense.getDate();
    CustomUuid oldCategoryUuid = expense.getCategoryUuid();
    boolean oldExcludeFromBudget = expense.isExcludeFromBudget();

    applyChanges(expense, categoryCustomUuid, request);
    expense.changePaymentMethod(paymentMethodUuid);

    // 이벤트 발행 - 금액, 거래 연월, 카테고리, 예산 제외가 바뀌거나 환급액이 줄면 예산 알림 체크를 트리거.
    // 환급액이 늘면 합계가 줄어든다. 이때 검사하면 이미 지나온 낮은 단계의 초과 알림이 새로 생기므로 검사하지 않는다.
    // 같은 달 안에서 날짜나 시각만 바뀐 것도 월 합계가 그대로라 검사하지 않는다
    boolean budgetAffected =
        oldAmount.compareTo(expense.getAmount()) != 0
            || expense.getRefundAmount().compareTo(oldRefundAmount) < 0
            || !YearMonth.from(oldDate).equals(YearMonth.from(expense.getDate()))
            || !oldCategoryUuid.equals(expense.getCategoryUuid())
            || oldExcludeFromBudget != expense.isExcludeFromBudget();
    if (budgetAffected) {
      eventPublisher.publishEvent(
          new ExpenseUpdatedEvent(
              expense.getUuid(),
              expense.getFamilyUuid(),
              expense.getUserUuid(),
              expense.getAmount(),
              oldAmount,
              expense.getDate()));
    }

    return toResponse(expense);
  }

  /** 수정한 뒤의 결제수단을 정한다. 지금 값과 다른 것을 새로 고를 때만 활성인지 확인해, 지운 결제수단이 달린 지출도 고칠 수 있게 한다. */
  private CustomUuid resolvePaymentMethod(Expense expense, CustomUuid requested, Boolean clear) {
    if (Boolean.TRUE.equals(clear)) {
      return null;
    }
    CustomUuid current = expense.getPaymentMethodUuid();
    if (requested == null || requested.equals(current)) {
      return current;
    }
    return paymentMethodService.requireActiveAfterFamilyLock(expense.getFamilyUuid(), requested);
  }

  /** 요청의 값을 모두 적용한다. 환급액은 바뀐 결제 금액으로 상한을 검사하고, 어긋나면 먼저 남긴 이력까지 함께 되돌린다. */
  private void applyChanges(
      Expense expense, CustomUuid categoryUuid, UpdateExpenseRequest request) {
    expense.update(categoryUuid, request.getAmount(), request.getDescription(), request.getDate());
    expense.updateRefund(request.getRefundAmount(), request.getRefundedOn(), businessToday());
    if (request.getExcludeFromBudget() != null) {
      expense.setExcludeFromBudget(request.getExcludeFromBudget());
    }
  }

  /** 지출 삭제 (Soft Delete) */
  @Transactional
  public void deleteExpense(CustomUuid userUuid, CustomUuid familyUuid, CustomUuid expenseUuid) {
    Expense expense = lockExpenseForWrite(userUuid, familyUuid, expenseUuid);

    saveRevision(expense);
    expense.delete();
  }

  /**
   * 가족을 잠그고 권한을 확인한 뒤 지출 행을 잠가 최신 값을 읽는다 (ADR-B31). 가족 잠금이 지출 잠금보다 먼저다.
   *
   * <p>가족 잠금은 트랜잭션의 첫 조회여야 한다. Hibernate 는 지출 행을 잠근 뒤 잠금 없이 다시 읽으므로, 권한을 먼저 조회하면 MySQL 의 옛 스냅샷에서
   * 카테고리 삭제로 옮겨지기 전 값을 읽는다.
   *
   * @throws BusinessException 지출이 없으면 EXPENSE_NOT_FOUND, URL 의 가족과 다르면 ACCESS_DENIED
   */
  private Expense lockExpenseForWrite(
      CustomUuid userUuid, CustomUuid familyUuid, CustomUuid expenseUuid) {
    familyRepository.lockActiveByUuid(familyUuid);
    familyValidationService.validateFamilyAccess(userUuid, familyUuid);
    expenseHistoryClock.beginWrite(familyUuid);

    Expense expense =
        expenseRepository
            .lockActiveByUuid(expenseUuid)
            .orElseThrow(
                () ->
                    new BusinessException(ErrorCode.EXPENSE_NOT_FOUND)
                        .addParameter("expenseUuid", expenseUuid.getValue()));

    // URL familyUuid와 지출의 familyUuid 일치 여부 검증 (IDOR 방지)
    if (!expense.getFamilyUuid().equals(familyUuid)) {
      throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }
    return expense;
  }

  private ExpenseResponse toResponse(Expense expense) {
    CustomUuid paymentMethodUuid = expense.getPaymentMethodUuid();
    Map<CustomUuid, String> names =
        paymentMethodUuid != null
            ? paymentMethodService.findNames(expense.getFamilyUuid(), List.of(paymentMethodUuid))
            : Map.of();
    return toResponse(expense, names);
  }

  private static ExpenseResponse toResponse(
      Expense expense, Map<CustomUuid, String> paymentMethodNames) {
    CustomUuid paymentMethodUuid = expense.getPaymentMethodUuid();
    // 불변 Map 은 null 키로 찾으면 예외를 던진다
    String name = paymentMethodUuid != null ? paymentMethodNames.get(paymentMethodUuid) : null;
    return ExpenseResponse.fromWithoutCategory(expense, name);
  }

  private static CustomUuid toUuidOrNull(String value) {
    return value != null ? CustomUuid.from(value) : null;
  }

  /** 한국 시간 오늘 (ADR-B21). */
  private LocalDate businessToday() {
    return LocalDate.now(clock.withZone(BusinessTime.ZONE));
  }

  /** 지금 트랜잭션이 정한 지출 시각으로 바꾸기 직전 값을 한 줄 남긴다. */
  private void saveRevision(Expense expense) {
    LocalDateTime changedAt = expenseHistoryClock.beginWrite(expense.getFamilyUuid());
    expenseRevisionRepository.save(ExpenseRevision.before(expense, changedAt));
  }
}
