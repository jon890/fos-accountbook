package com.bifos.accountbook.recurring.domain.value;

/** 반복 수입 일정 종류. 말일은 달마다 실제 마지막 날로 계산한다. */
public enum RecurringIncomeScheduleKind {
  DAY_OF_MONTH,
  LAST_DAY
}
