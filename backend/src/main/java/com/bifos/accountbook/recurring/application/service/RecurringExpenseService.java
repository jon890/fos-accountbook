package com.bifos.accountbook.recurring.application.service;

import com.bifos.accountbook.category.application.dto.CategoryInfo;
import com.bifos.accountbook.category.application.dto.CategoryResponse;
import com.bifos.accountbook.category.application.service.CategoryService;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.family.application.access.FamilyUuid;
import com.bifos.accountbook.family.application.access.FamilyValidationService;
import com.bifos.accountbook.family.application.access.UserUuid;
import com.bifos.accountbook.family.application.access.ValidateFamilyAccess;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.recurring.application.dto.RecurringExpenseDto;
import com.bifos.accountbook.recurring.domain.entity.RecurringExpense;
import com.bifos.accountbook.recurring.domain.repository.RecurringExpenseRepository;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.utils.BusinessTime;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RecurringExpenseService {

  private static final DateTimeFormatter YEAR_MONTH_FORMATTER =
      DateTimeFormatter.ofPattern("yyyy-MM");

  private final RecurringExpenseRepository recurringExpenseRepository;
  private final CategoryRepository categoryRepository;
  private final CategoryService categoryService;
  private final FamilyRepository familyRepository;
  private final FamilyValidationService familyValidationService;
  private final Clock clock;

  @Transactional
  public RecurringExpenseDto.Response create(
      CustomUuid userUuid, CustomUuid familyUuid, RecurringExpenseDto.Create dto) {

    lockFamilyForMember(userUuid, familyUuid);
    validateDayOfMonth(dto.getDayOfMonth());

    CustomUuid categoryCustomUuid = CustomUuid.from(dto.getCategoryUuid());
    CategoryResponse categoryResponse =
        categoryService.validateAndFindAfterFamilyLock(
            familyUuid, categoryCustomUuid, CategoryType.EXPENSE);

    RecurringExpense entity =
        RecurringExpense.builder()
            .familyUuid(familyUuid.getValue())
            .categoryUuid(dto.getCategoryUuid())
            .userUuid(userUuid.getValue())
            .name(dto.getName())
            .amount(dto.getAmount())
            .dayOfMonth(dto.getDayOfMonth())
            .build();

    entity = recurringExpenseRepository.save(entity);

    String currentYearMonth =
        LocalDate.now(clock.withZone(BusinessTime.ZONE)).format(YEAR_MONTH_FORMATTER);
    boolean generated =
        recurringExpenseRepository.existsByRecurringExpenseUuidAndYearMonth(
            entity.getUuid().getValue(), currentYearMonth);

    return RecurringExpenseDto.Response.from(entity, generated, categoryResponse.toCategoryInfo());
  }

  @ValidateFamilyAccess
  public List<RecurringExpenseDto.Response> getAll(
      @UserUuid CustomUuid userUuid, @FamilyUuid CustomUuid familyUuid, String yearMonth) {

    List<RecurringExpense> entities =
        recurringExpenseRepository.findAllActiveByFamilyUuid(familyUuid.getValue());

    // 카테고리 맵 생성 (캐시 활용)
    Map<String, CategoryInfo> categoryMap =
        categoryService.getFamilyCategoriesEntity(familyUuid).stream()
            .collect(Collectors.toMap(c -> c.getUuid().getValue(), CategoryInfo::from));

    String targetYearMonth =
        yearMonth != null
            ? yearMonth
            : LocalDate.now(clock.withZone(BusinessTime.ZONE)).format(YEAR_MONTH_FORMATTER);

    return entities.stream()
        .map(
            entity -> {
              boolean generated =
                  recurringExpenseRepository.existsByRecurringExpenseUuidAndYearMonth(
                      entity.getUuid().getValue(), targetYearMonth);
              CategoryInfo category = categoryMap.get(entity.getCategoryUuid());
              return RecurringExpenseDto.Response.from(entity, generated, category);
            })
        .collect(Collectors.toList());
  }

  @ValidateFamilyAccess
  public BigDecimal getMonthlyTotal(
      @UserUuid CustomUuid userUuid, @FamilyUuid CustomUuid familyUuid) {

    return recurringExpenseRepository.sumActiveAmountByFamilyUuid(familyUuid.getValue());
  }

  @Transactional
  public RecurringExpenseDto.Response update(
      CustomUuid userUuid, CustomUuid familyUuid, CustomUuid uuid, RecurringExpenseDto.Update dto) {

    lockFamilyForMember(userUuid, familyUuid);
    RecurringExpense entity =
        recurringExpenseRepository
            .findActiveByUuid(uuid)
            .orElseThrow(
                () ->
                    new BusinessException(ErrorCode.RECURRING_EXPENSE_NOT_FOUND)
                        .addParameter("uuid", uuid.getValue()));

    if (!entity.getFamilyUuid().equals(familyUuid.getValue())) {
      throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }

    if (dto.getDayOfMonth() != null) {
      validateDayOfMonth(dto.getDayOfMonth());
    }

    if (dto.getCategoryUuid() != null) {
      CustomUuid categoryCustomUuid = CustomUuid.from(dto.getCategoryUuid());
      categoryService.validateAndFindAfterFamilyLock(
          familyUuid, categoryCustomUuid, CategoryType.EXPENSE);
    }

    entity.update(dto.getCategoryUuid(), dto.getName(), dto.getAmount(), dto.getDayOfMonth());

    String currentYearMonth =
        LocalDate.now(clock.withZone(BusinessTime.ZONE)).format(YEAR_MONTH_FORMATTER);
    boolean generated =
        recurringExpenseRepository.existsByRecurringExpenseUuidAndYearMonth(
            entity.getUuid().getValue(), currentYearMonth);

    // 업데이트 후 카테고리 정보 조회
    CategoryInfo category =
        CategoryInfo.from(
            categoryService.getFamilyCategoriesEntity(familyUuid).stream()
                .filter(c -> c.getUuid().getValue().equals(entity.getCategoryUuid()))
                .findFirst()
                .orElse(null));

    return RecurringExpenseDto.Response.from(entity, generated, category);
  }

  @ValidateFamilyAccess
  @Transactional
  public void delete(
      @UserUuid CustomUuid userUuid, @FamilyUuid CustomUuid familyUuid, CustomUuid uuid) {

    RecurringExpense entity =
        recurringExpenseRepository
            .findActiveByUuid(uuid)
            .orElseThrow(
                () ->
                    new BusinessException(ErrorCode.RECURRING_EXPENSE_NOT_FOUND)
                        .addParameter("uuid", uuid.getValue()));

    if (!entity.getFamilyUuid().equals(familyUuid.getValue())) {
      throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }

    entity.end();
  }

  @Transactional
  public void moveRecurringExpensesToDefaultCategory(
      CustomUuid familyUuid, CustomUuid oldCategoryUuid) {
    Category defaultCategory =
        categoryRepository
            .getDefaultCategoryByFamily(familyUuid, CategoryType.EXPENSE)
            .orElseThrow(() -> new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));

    recurringExpenseRepository.moveRecurringExpenses(oldCategoryUuid, defaultCategory.getUuid());
  }

  /**
   * 카테고리 삭제와 줄을 서도록 가족을 잠그고 권한을 확인한다. 잠금이 트랜잭션의 첫 조회여야 해서 권한을 먼저 조회하는 {@link ValidateFamilyAccess}
   * 를 쓰지 않는다.
   */
  private void lockFamilyForMember(CustomUuid userUuid, CustomUuid familyUuid) {
    var family = familyRepository.lockActiveByUuid(familyUuid);
    familyValidationService.validateFamilyAccess(userUuid, familyUuid);
    family.orElseThrow(() -> new BusinessException(ErrorCode.FAMILY_NOT_FOUND));
  }

  private void validateDayOfMonth(int dayOfMonth) {
    if (dayOfMonth < 1 || dayOfMonth > 28) {
      throw new BusinessException(ErrorCode.INVALID_DAY_OF_MONTH)
          .addParameter("dayOfMonth", String.valueOf(dayOfMonth));
    }
  }
}
