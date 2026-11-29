package com.bifos.accountbook.recurring.domain.value;

import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;

public record RecurringIncomeSchedule(int storedDay) {

  public RecurringIncomeSchedule {
    if (storedDay < 0 || storedDay > 31) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "반복 수입 기록일은 1~31일 또는 말일이어야 합니다");
    }
  }

  public static RecurringIncomeSchedule lastDay() {
    return new RecurringIncomeSchedule(0);
  }
}
