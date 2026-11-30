package com.bifos.accountbook.recurring.application.dto;

import com.bifos.accountbook.category.application.dto.CategoryInfo;
import com.bifos.accountbook.recurring.domain.entity.RecurringIncome;
import com.bifos.accountbook.recurring.domain.value.RecurringIncomeSchedule;
import com.bifos.accountbook.recurring.domain.value.RecurringIncomeScheduleKind;
import java.math.BigDecimal;

/** 반복 수입 설정과 조회한 달의 처리 여부. 카테고리가 가족 목록에 없으면 category 는 null 이다. */
public record RecurringIncomeInfo(
    String uuid,
    String name,
    BigDecimal amount,
    String categoryUuid,
    CategoryInfo category,
    RecurringIncomeScheduleKind kind,
    Integer dayOfMonth,
    boolean processedForMonth) {

  public static RecurringIncomeInfo from(
      RecurringIncome income, CategoryInfo category, boolean processedForMonth) {
    RecurringIncomeSchedule schedule =
        RecurringIncomeSchedule.fromStoredDay(income.getDayOfMonth());
    return new RecurringIncomeInfo(
        income.getUuid().getValue(),
        income.getName(),
        income.getAmount(),
        income.getCategoryUuid().getValue(),
        category,
        schedule.kind(),
        schedule.dayOfMonthOrNull(),
        processedForMonth);
  }
}
