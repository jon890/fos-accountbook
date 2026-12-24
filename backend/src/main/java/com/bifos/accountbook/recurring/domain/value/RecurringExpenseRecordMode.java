package com.bifos.accountbook.recurring.domain.value;

import com.bifos.accountbook.shared.value.CodeEnum;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 반복 지출을 기록하는 방식. */
@Getter
@RequiredArgsConstructor
public enum RecurringExpenseRecordMode implements CodeEnum {
  /** 예정일에 설정 금액으로 자동 기록한다. */
  AUTO("AUTO"),

  /** 사용자가 금액과 날짜를 확인한 뒤에만 기록한다. */
  CONFIRM("CONFIRM");

  private final String code;
}
