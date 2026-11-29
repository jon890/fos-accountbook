package com.bifos.accountbook.recurring.presentation.dto;

import com.bifos.accountbook.category.application.dto.CategoryInfo;
import com.bifos.accountbook.recurring.application.dto.RecurringIncomeInfo;
import com.bifos.accountbook.recurring.domain.value.RecurringIncomeScheduleKind;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecurringIncomeResponse {

  private String uuid;
  private String name;
  private BigDecimal amount;
  private String categoryUuid;
  private CategoryInfo category;
  private Schedule schedule;
  private boolean processedForMonth;

  /** 말일이면 dayOfMonth 는 null 이다. */
  public record Schedule(RecurringIncomeScheduleKind kind, Integer dayOfMonth) {}

  public static RecurringIncomeResponse from(RecurringIncomeInfo info) {
    return RecurringIncomeResponse.builder()
        .uuid(info.uuid())
        .name(info.name())
        .amount(info.amount())
        .categoryUuid(info.categoryUuid())
        .category(info.category())
        .schedule(new Schedule(info.kind(), info.dayOfMonth()))
        .processedForMonth(info.processedForMonth())
        .build();
  }
}
