package com.bifos.accountbook.recurring.application.service;

import com.bifos.accountbook.category.application.dto.CategoryInfo;
import com.bifos.accountbook.category.application.service.CategoryService;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.family.application.access.FamilyValidationService;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.recurring.application.dto.RecurringIncomeInfo;
import com.bifos.accountbook.recurring.domain.entity.RecurringIncome;
import com.bifos.accountbook.recurring.domain.repository.RecurringIncomeRepository;
import com.bifos.accountbook.recurring.domain.repository.RecurringIncomeRunRepository;
import com.bifos.accountbook.recurring.domain.value.RecurringIncomeSchedule;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.utils.BusinessTime;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RecurringIncomeService {

  private final RecurringIncomeRepository recurringIncomeRepository;
  private final RecurringIncomeRunRepository recurringIncomeRunRepository;
  private final CategoryService categoryService;
  private final CategoryRepository categoryRepository;
  private final FamilyRepository familyRepository;
  private final FamilyValidationService familyValidationService;
  private final Clock clock;

  public record Settings(
      CustomUuid categoryUuid, String name, BigDecimal amount, RecurringIncomeSchedule schedule) {}

  @Transactional
  public RecurringIncomeInfo create(CustomUuid userUuid, CustomUuid familyUuid, Settings settings) {
    lockFamilyForMember(userUuid, familyUuid);
    if (settings.categoryUuid() == null
        || settings.name() == null
        || settings.amount() == null
        || settings.schedule() == null) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "반복 수입 설정의 필수 값이 누락되었습니다");
    }
    validateSettings(familyUuid, settings);
    RecurringIncome saved =
        recurringIncomeRepository.save(
            RecurringIncome.builder()
                .familyUuid(familyUuid)
                .categoryUuid(settings.categoryUuid())
                .userUuid(userUuid)
                .name(settings.name())
                .amount(settings.amount())
                .schedule(settings.schedule())
                .effectiveFrom(nextBusinessDate())
                .build());
    return toInfo(familyUuid, saved);
  }

  @Transactional
  public RecurringIncomeInfo update(
      CustomUuid userUuid, CustomUuid familyUuid, CustomUuid uuid, Settings settings) {
    lockFamilyForMember(userUuid, familyUuid);
    RecurringIncome income = findActive(familyUuid, uuid);
    validateSettings(familyUuid, settings);
    income.update(
        settings.categoryUuid(),
        settings.name(),
        settings.amount(),
        settings.schedule(),
        nextBusinessDate());
    return toInfo(familyUuid, income);
  }

  /** 활성 설정 목록과 요청 월의 처리 여부. month 가 null 이면 한국 시간 이번 달이다. */
  public List<RecurringIncomeInfo> getAll(
      CustomUuid userUuid, CustomUuid familyUuid, YearMonth month) {
    familyValidationService.validateFamilyAccess(userUuid, familyUuid);
    YearMonth target = month != null ? month : currentMonth();
    List<RecurringIncome> incomes = recurringIncomeRepository.findAllActiveByFamilyUuid(familyUuid);
    Set<CustomUuid> processed =
        recurringIncomeRunRepository.findProcessedUuids(
            incomes.stream().map(RecurringIncome::getUuid).toList(), target);
    Map<CustomUuid, CategoryInfo> categories = categoryMap(familyUuid);
    return incomes.stream()
        .map(
            income ->
                RecurringIncomeInfo.from(
                    income,
                    categories.get(income.getCategoryUuid()),
                    processed.contains(income.getUuid())))
        .toList();
  }

  @Transactional
  public void end(CustomUuid userUuid, CustomUuid familyUuid, CustomUuid uuid) {
    lockFamilyForMember(userUuid, familyUuid);
    findActive(familyUuid, uuid).end();
  }

  /** 카테고리 삭제 트랜잭션이 가족 행을 잠근 상태에서 호출한다. */
  @Transactional(propagation = Propagation.MANDATORY)
  public void moveToDefaultCategory(CustomUuid familyUuid, CustomUuid oldCategoryUuid) {
    Category defaultCategory =
        categoryRepository
            .getDefaultCategoryByFamily(familyUuid, CategoryType.INCOME)
            .orElseThrow(() -> new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));
    recurringIncomeRepository.moveCategory(familyUuid, oldCategoryUuid, defaultCategory.getUuid());
  }

  private void lockFamilyForMember(CustomUuid userUuid, CustomUuid familyUuid) {
    var family = familyRepository.lockActiveByUuid(familyUuid);
    familyValidationService.validateFamilyAccess(userUuid, familyUuid);
    family.orElseThrow(() -> new BusinessException(ErrorCode.FAMILY_NOT_FOUND));
  }

  private RecurringIncome findActive(CustomUuid familyUuid, CustomUuid uuid) {
    return recurringIncomeRepository
        .findActiveByFamilyUuidAndUuid(familyUuid, uuid)
        .orElseThrow(
            () ->
                new BusinessException(ErrorCode.RECURRING_INCOME_NOT_FOUND)
                    .addParameter("uuid", uuid.getValue()));
  }

  private RecurringIncomeInfo toInfo(CustomUuid familyUuid, RecurringIncome income) {
    boolean processed =
        recurringIncomeRunRepository.existsByRecurringIncomeUuidAndYearMonth(
            income.getUuid(), currentMonth());
    return RecurringIncomeInfo.from(
        income, categoryMap(familyUuid).get(income.getCategoryUuid()), processed);
  }

  private Map<CustomUuid, CategoryInfo> categoryMap(CustomUuid familyUuid) {
    return categoryService.getFamilyCategoriesEntity(familyUuid).stream()
        .collect(Collectors.toMap(Category::getUuid, CategoryInfo::from, (a, b) -> a));
  }

  private YearMonth currentMonth() {
    return YearMonth.now(clock.withZone(BusinessTime.ZONE));
  }

  private LocalDate nextBusinessDate() {
    return LocalDate.now(clock.withZone(BusinessTime.ZONE)).plusDays(1);
  }

  private void validateSettings(CustomUuid familyUuid, Settings settings) {
    if (settings.name() != null && (settings.name().isBlank() || settings.name().length() > 100)) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "이름은 1~100자여야 합니다");
    }
    BigDecimal amount = settings.amount();
    if (amount != null
        && (amount.signum() <= 0
            || amount.scale() > 2
            || (long) amount.precision() - amount.scale() > 10)) {
      throw new BusinessException(ErrorCode.INVALID_INCOME_AMOUNT);
    }
    if (settings.categoryUuid() != null) {
      categoryService.validateActiveCategory(
          familyUuid, settings.categoryUuid(), CategoryType.INCOME);
    }
  }
}
