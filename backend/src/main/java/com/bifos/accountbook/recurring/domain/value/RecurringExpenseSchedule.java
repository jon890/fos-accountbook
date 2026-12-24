package com.bifos.accountbook.recurring.domain.value;

import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.stream.IntStream;

/**
 * 반복 지출을 내는 달과 날짜, 기록 방식.
 *
 * @param payDay 납부일 1~31. 말일은 0
 * @param payMonthBits 내는 달. 1월이 1, 2월이 2, 3월이 4인 비트의 합이고 4095 는 매달이다
 * @param recordMode 기록 방식
 */
public record RecurringExpenseSchedule(
    int payDay, int payMonthBits, RecurringExpenseRecordMode recordMode) {

  public static final int EVERY_MONTH = 0b1111_1111_1111;

  private static final int LAST_DAY = 0;
  private static final int MAX_DAY = 31;

  /** 이 기능이 없던 백엔드가 받던 마지막 납부일. */
  private static final int MAX_BASIC_DAY = 28;

  /** 등록 요청의 일정. 납부일이나 말일 가운데 하나는 꼭 있어야 하고, 나머지는 매달과 자동 기록이 기본이다. */
  public static RecurringExpenseSchedule create(
      Integer dayOfMonth,
      Boolean lastDay,
      List<Integer> payMonths,
      RecurringExpenseRecordMode recordMode) {
    Integer payDay = toPayDay(dayOfMonth, lastDay);
    if (payDay == null) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "결제일은 필수입니다");
    }
    return new RecurringExpenseSchedule(
        payDay,
        payMonths != null ? toBits(payMonths) : EVERY_MONTH,
        recordMode != null ? recordMode : RecurringExpenseRecordMode.AUTO);
  }

  /** 수정 요청을 반영한 일정. null 은 보내지 않은 값이라 지금 값을 유지한다. */
  public RecurringExpenseSchedule change(
      Integer newDayOfMonth,
      Boolean newLastDay,
      List<Integer> newPayMonths,
      RecurringExpenseRecordMode newRecordMode) {
    Integer newPayDay = toPayDay(newDayOfMonth, newLastDay);
    if (newPayDay == null && Boolean.FALSE.equals(newLastDay) && lastDay()) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "말일을 풀려면 결제일을 함께 보내야 합니다");
    }
    return new RecurringExpenseSchedule(
        newPayDay != null ? newPayDay : payDay,
        newPayMonths != null ? toBits(newPayMonths) : payMonthBits,
        newRecordMode != null ? newRecordMode : recordMode);
  }

  public boolean lastDay() {
    return payDay == LAST_DAY;
  }

  /** 응답과 정렬에 쓰는 납부일. 말일은 31 로 본다. */
  public int displayDay() {
    return lastDay() ? MAX_DAY : payDay;
  }

  /** 내는 달을 1~12 의 오름차순으로 돌려준다. */
  public List<Integer> payMonths() {
    return IntStream.rangeClosed(1, 12).filter(this::containsMonth).boxed().toList();
  }

  public boolean isPaidIn(YearMonth month) {
    return containsMonth(month.getMonthValue());
  }

  /** 그 달의 예정일. 내지 않는 달이면 null 이다. 없는 날짜는 말일로 보며 계산은 반복 수입과 같다. */
  public LocalDate dueDateIn(YearMonth month) {
    return isPaidIn(month) ? RecurringIncomeSchedule.fromStoredDay(payDay).dateIn(month) : null;
  }

  /** 이 기능이 없던 백엔드가 그대로 처리해도 되는 일정인지. 매달 1~28일에 자동 기록하는 설정만 그렇다. */
  public boolean isBasic() {
    return payMonthBits == EVERY_MONTH
        && recordMode == RecurringExpenseRecordMode.AUTO
        && !lastDay()
        && payDay <= MAX_BASIC_DAY;
  }

  private boolean containsMonth(int monthValue) {
    return (payMonthBits & bitOf(monthValue)) != 0;
  }

  /** 요청의 납부일을 저장 값으로 바꾼다. 납부일도 말일도 정하지 않았으면 null 이다. */
  private static Integer toPayDay(Integer dayOfMonth, Boolean lastDay) {
    if (Boolean.TRUE.equals(lastDay)) {
      if (dayOfMonth != null) {
        throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "말일에는 결제일을 함께 보내지 않습니다");
      }
      return LAST_DAY;
    }
    if (dayOfMonth != null && (dayOfMonth < 1 || dayOfMonth > MAX_DAY)) {
      throw new BusinessException(ErrorCode.INVALID_DAY_OF_MONTH)
          .addParameter("dayOfMonth", String.valueOf(dayOfMonth));
    }
    return dayOfMonth;
  }

  private static int toBits(List<Integer> payMonths) {
    if (payMonths.isEmpty()) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "납부하는 달을 하나 이상 골라야 합니다");
    }
    int bits = 0;
    for (Integer month : payMonths) {
      if (month == null || month < 1 || month > 12 || (bits & bitOf(month)) != 0) {
        throw new BusinessException(
            ErrorCode.INVALID_INPUT_VALUE, "납부하는 달은 1~12 의 겹치지 않는 값이어야 합니다");
      }
      bits |= bitOf(month);
    }
    return bits;
  }

  private static int bitOf(int monthValue) {
    return 1 << (monthValue - 1);
  }
}
