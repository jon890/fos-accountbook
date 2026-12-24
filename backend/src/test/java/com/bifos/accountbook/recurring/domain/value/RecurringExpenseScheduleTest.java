package com.bifos.accountbook.recurring.domain.value;

import static com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode.AUTO;
import static com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode.CONFIRM;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("반복 지출 일정")
class RecurringExpenseScheduleTest {

  @ParameterizedTest(name = "{0}일 설정의 {1} 예정일은 {2}")
  @CsvSource({
    "31, 2026-06, 2026-06-30",
    "31, 2026-07, 2026-07-31",
    "30, 2027-02, 2027-02-28",
    "29, 2028-02, 2028-02-29",
    "31, 2028-02, 2028-02-29",
    "15, 2026-06, 2026-06-15",
  })
  @DisplayName("그 달에 없는 날짜는 말일로 본다")
  void dueDateFallsBackToMonthEnd(int day, YearMonth month, LocalDate expected) {
    assertThat(create(day, null, null, null).dueDateIn(month)).isEqualTo(expected);
  }

  @ParameterizedTest(name = "{0} 말일은 {1}")
  @CsvSource({"2027-02, 2027-02-28", "2028-02, 2028-02-29", "2026-06, 2026-06-30"})
  @DisplayName("말일 설정은 평년과 윤년의 실제 마지막 날을 예정일로 한다")
  void lastDayFollowsMonthLength(YearMonth month, LocalDate expected) {
    RecurringExpenseSchedule schedule = create(null, true, null, null);

    assertThat(schedule.lastDay()).isTrue();
    assertThat(schedule.displayDay()).isEqualTo(31);
    assertThat(schedule.dueDateIn(month)).isEqualTo(expected);
  }

  @Test
  @DisplayName("고른 달에만 예정일이 있고 응답할 달은 오름차순이다")
  void dueDateExistsOnlyInPayMonths() {
    RecurringExpenseSchedule schedule = create(15, false, List.of(12, 6), CONFIRM);

    assertThat(schedule.payMonths()).containsExactly(6, 12);
    assertThat(schedule.dueDateIn(YearMonth.of(2026, 6))).isEqualTo("2026-06-15");
    assertThat(schedule.dueDateIn(YearMonth.of(2026, 7))).isNull();
    assertThat(schedule.dueDateIn(YearMonth.of(2026, 12))).isEqualTo("2026-12-15");
  }

  @Test
  @DisplayName("납부일만 정하면 매달 자동 기록하는 일정이다")
  void defaultsToEveryMonthAuto() {
    RecurringExpenseSchedule schedule = create(15, null, null, null);

    assertThat(schedule.payMonths()).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12);
    assertThat(schedule.recordMode()).isEqualTo(AUTO);
    assertThat(schedule.lastDay()).isFalse();
  }

  @Test
  @DisplayName("보내지 않은 값은 유지하고, 날짜만 보내면 말일이 풀린다")
  void changeKeepsOmittedValues() {
    RecurringExpenseSchedule lastDay = create(null, true, List.of(6, 12), CONFIRM);

    assertThat(lastDay.change(null, null, null, null)).isEqualTo(lastDay);
    assertThat(lastDay.change(20, null, null, null))
        .isEqualTo(create(20, null, List.of(6, 12), CONFIRM));
    assertThat(lastDay.change(null, null, List.of(3), AUTO))
        .isEqualTo(create(null, true, List.of(3), AUTO));
    assertThat(create(20, null, null, null).change(null, true, null, null))
        .isEqualTo(create(null, true, null, null));
    assertThat(create(20, null, null, null).change(null, false, null, null))
        .isEqualTo(create(20, null, null, null));
  }

  @Test
  @DisplayName("날짜를 알 수 없거나 말일과 날짜를 함께 보내면 거절한다")
  void rejectsAmbiguousDay() {
    RecurringExpenseSchedule lastDay = create(null, true, null, null);

    assertRejected(() -> create(null, null, null, null), ErrorCode.INVALID_INPUT_VALUE);
    assertRejected(() -> create(31, true, null, null), ErrorCode.INVALID_INPUT_VALUE);
    assertRejected(() -> lastDay.change(null, false, null, null), ErrorCode.INVALID_INPUT_VALUE);
    assertRejected(() -> lastDay.change(31, true, null, null), ErrorCode.INVALID_INPUT_VALUE);
    assertRejected(() -> create(0, null, null, null), ErrorCode.INVALID_DAY_OF_MONTH);
    assertRejected(() -> create(32, null, null, null), ErrorCode.INVALID_DAY_OF_MONTH);
  }

  @Test
  @DisplayName("납부하는 달이 비었거나 겹치거나 1~12 밖이면 거절한다")
  void rejectsInvalidPayMonths() {
    for (List<Integer> months :
        List.of(
            List.<Integer>of(),
            List.of(0),
            List.of(13),
            List.of(6, 6),
            Arrays.asList(6, (Integer) null))) {
      assertRejected(() -> create(15, null, months, null), ErrorCode.INVALID_INPUT_VALUE);
    }
  }

  private static RecurringExpenseSchedule create(
      Integer day, Boolean lastDay, List<Integer> months, RecurringExpenseRecordMode mode) {
    return RecurringExpenseSchedule.create(day, lastDay, months, mode);
  }

  private static void assertRejected(ThrowingCallable call, ErrorCode code) {
    assertThatThrownBy(call)
        .isInstanceOfSatisfying(
            BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
  }
}
