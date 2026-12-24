package com.bifos.accountbook.recurring.domain.value;

/** 조회한 달에 대한 반복 지출의 상태. 위에서부터 처음 맞는 값이다. */
public enum RecurringExpenseMonthStatus {
  /** 그 달에 내지 않는다. */
  NOT_DUE,

  /** 그 달의 지출을 기록했다. 기록한 뒤 지운 지출도 센다. */
  RECORDED,

  /** 예정일이 적용 시작일보다 이르다. */
  NOT_APPLIED,

  /** 사용자의 확인을 기다린다. */
  PENDING,

  /** 예정일이 오늘이거나 그 뒤다. */
  SCHEDULED,

  /** 자동 기록을 놓쳤거나 확인 기한이 지났다. */
  MISSED
}
