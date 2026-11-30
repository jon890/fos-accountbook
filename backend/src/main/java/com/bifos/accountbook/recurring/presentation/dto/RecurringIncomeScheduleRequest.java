package com.bifos.accountbook.recurring.presentation.dto;

import com.bifos.accountbook.recurring.domain.value.RecurringIncomeSchedule;
import com.bifos.accountbook.recurring.domain.value.RecurringIncomeScheduleKind;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 일자 지정은 dayOfMonth 1~31 이 필수이고, 말일은 dayOfMonth 를 보내지 않는다. */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class RecurringIncomeScheduleRequest {

  @NotNull(message = "일정 종류는 필수입니다")
  private RecurringIncomeScheduleKind kind;

  private Integer dayOfMonth;

  public RecurringIncomeSchedule toSchedule() {
    return RecurringIncomeSchedule.of(kind, dayOfMonth);
  }
}
