package com.bifos.accountbook.recurring.domain.value;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bifos.accountbook.shared.exception.BusinessException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("반복 수입 일정 계산")
class RecurringIncomeScheduleTest {

  @Test
  @DisplayName("31일 설정은 30일까지인 달에 말일로 기록하고 31일이 있는 달에는 31일로 돌아온다")
  void day31FallsBackToLastDayOnlyInShortMonths() {
    var schedule = new RecurringIncomeSchedule(31);
    assertThat(schedule.dateIn(YearMonth.of(2026, 4))).isEqualTo(LocalDate.of(2026, 4, 30));
    assertThat(schedule.dateIn(YearMonth.of(2026, 5))).isEqualTo(LocalDate.of(2026, 5, 31));
    assertThat(schedule.dateIn(YearMonth.of(2027, 2))).isEqualTo(LocalDate.of(2027, 2, 28));
  }

  @Test
  @DisplayName("말일 설정은 평년과 윤년 2월, 12월의 실제 마지막 날이다")
  void lastDayUsesActualMonthLength() {
    var schedule = RecurringIncomeSchedule.lastDay();
    assertThat(schedule.dateIn(YearMonth.of(2027, 2))).isEqualTo(LocalDate.of(2027, 2, 28));
    assertThat(schedule.dateIn(YearMonth.of(2028, 2))).isEqualTo(LocalDate.of(2028, 2, 29));
    assertThat(schedule.dateIn(YearMonth.of(2026, 12))).isEqualTo(LocalDate.of(2026, 12, 31));
  }

  @Test
  @DisplayName("주말이어도 영업일로 옮기지 않고 달력 날짜를 따른다")
  void keepsCalendarDateOnWeekends() {
    LocalDate date = new RecurringIncomeSchedule(25).dateIn(YearMonth.of(2026, 4));
    assertThat(date).isEqualTo(LocalDate.of(2026, 4, 25));
    assertThat(date.getDayOfWeek()).isEqualTo(DayOfWeek.SATURDAY);
  }

  @Test
  @DisplayName("API 일정 표현을 저장 값으로 바꾸고 어긋난 조합은 거절한다")
  void convertsApiSchedule() {
    assertThat(RecurringIncomeSchedule.of(RecurringIncomeScheduleKind.LAST_DAY, null).storedDay())
        .isZero();
    var day = RecurringIncomeSchedule.of(RecurringIncomeScheduleKind.DAY_OF_MONTH, 31);
    assertThat(day.kind()).isEqualTo(RecurringIncomeScheduleKind.DAY_OF_MONTH);
    assertThat(day.dayOfMonthOrNull()).isEqualTo(31);
    assertThat(RecurringIncomeSchedule.lastDay().dayOfMonthOrNull()).isNull();

    assertThatThrownBy(() -> RecurringIncomeSchedule.of(RecurringIncomeScheduleKind.LAST_DAY, 1))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(
            () -> RecurringIncomeSchedule.of(RecurringIncomeScheduleKind.DAY_OF_MONTH, null))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(
            () -> RecurringIncomeSchedule.of(RecurringIncomeScheduleKind.DAY_OF_MONTH, 0))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(
            () -> RecurringIncomeSchedule.of(RecurringIncomeScheduleKind.DAY_OF_MONTH, 32))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> RecurringIncomeSchedule.of(null, 1))
        .isInstanceOf(BusinessException.class);
  }
}
