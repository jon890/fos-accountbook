package com.bifos.accountbook.recurring.domain.value;

import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import java.time.LocalDate;
import java.time.YearMonth;

/** 저장 값 {@code storedDay} 는 말일을 0, 일자 지정은 1~31 로 보존한다. */
public record RecurringIncomeSchedule(int storedDay) {

  private static final int LAST_DAY = 0;

  public RecurringIncomeSchedule {
    if (storedDay < LAST_DAY || storedDay > 31) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "반복 수입 기록일은 1~31일 또는 말일이어야 합니다");
    }
  }

  public static RecurringIncomeSchedule lastDay() {
    return new RecurringIncomeSchedule(LAST_DAY);
  }

  /** API 의 일정 표현을 저장 값으로 바꾼다. 일자 지정은 일자가 필수이고 말일은 일자를 받지 않는다. */
  public static RecurringIncomeSchedule of(RecurringIncomeScheduleKind kind, Integer dayOfMonth) {
    if (kind == null) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "반복 수입 일정 종류는 필수입니다");
    }
    if (kind == RecurringIncomeScheduleKind.LAST_DAY) {
      if (dayOfMonth != null) {
        throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "말일 일정에는 일자를 지정하지 않습니다");
      }
      return lastDay();
    }
    if (dayOfMonth == null || dayOfMonth < 1 || dayOfMonth > 31) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "반복 수입 기록일은 1~31일이어야 합니다");
    }
    return new RecurringIncomeSchedule(dayOfMonth);
  }

  public static RecurringIncomeSchedule fromStoredDay(int storedDay) {
    return new RecurringIncomeSchedule(storedDay);
  }

  public RecurringIncomeScheduleKind kind() {
    return storedDay == LAST_DAY
        ? RecurringIncomeScheduleKind.LAST_DAY
        : RecurringIncomeScheduleKind.DAY_OF_MONTH;
  }

  /** 그 달의 예정일. 말일이거나 지정일이 없는 짧은 달이면 그 달의 마지막 날이다. 주말·공휴일도 달력 날짜를 따른다. */
  public LocalDate dateIn(YearMonth month) {
    int lastDay = month.lengthOfMonth();
    int day = storedDay == LAST_DAY ? lastDay : Math.min(storedDay, lastDay);
    return month.atDay(day);
  }

  public Integer dayOfMonthOrNull() {
    return storedDay == LAST_DAY ? null : storedDay;
  }
}
