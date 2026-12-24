package com.bifos.accountbook.recurring.domain.entity;

import static com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode.AUTO;
import static com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode.CONFIRM;
import static org.assertj.core.api.Assertions.assertThat;

import com.bifos.accountbook.recurring.domain.value.RecurringExpenseMonthStatus;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseSchedule;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("반복 지출 설정")
class RecurringExpenseTest {

  private static final LocalDate EFFECTIVE_FROM = LocalDate.of(2026, 5, 2);
  private static final RecurringExpenseSchedule MONTHLY_15 =
      RecurringExpenseSchedule.create(15, null, null, null);

  @ParameterizedTest(name = "오늘 {0}, 적용 시작 {1}: {2} 의 예정일은 {3}")
  @CsvSource(
      nullValues = "null",
      value = {
        "2026-06-14, 2026-05-02, 2026-06, 2026-06-15",
        "2026-06-15, 2026-05-02, 2026-06, 2026-06-15",
        "2026-06-15, 2026-05-02, 2026-07, 2026-07-15",
        "2026-06-16, 2026-05-02, 2026-06, 2026-06-15",
        "2026-06-16, 2026-06-16, 2026-06, null",
        "2026-06-14, 2026-06-16, 2026-06, null"
      })
  @DisplayName("자동으로 기록할 예정일은 오늘이나 그 뒤와, 이번 달에 놓쳐 보충할 날이다")
  void upcomingAutoRecordDate(
      LocalDate today, LocalDate effectiveFrom, YearMonth month, LocalDate expected) {
    assertThat(register(MONTHLY_15, effectiveFrom).upcomingAutoRecordDate(month, today))
        .isEqualTo(expected);
  }

  @Test
  @DisplayName("확인 방식이거나 납부하지 않는 달이면 자동으로 기록할 예정일이 없다")
  void noUpcomingAutoRecordDate() {
    LocalDate today = LocalDate.of(2026, 6, 1);
    YearMonth june = YearMonth.of(2026, 6);

    assertThat(
            register(RecurringExpenseSchedule.create(15, null, null, CONFIRM), EFFECTIVE_FROM)
                .upcomingAutoRecordDate(june, today))
        .isNull();
    assertThat(
            register(RecurringExpenseSchedule.create(15, null, List.of(12), AUTO), EFFECTIVE_FROM)
                .upcomingAutoRecordDate(june, today))
        .isNull();
  }

  @Nested
  @DisplayName("이전 백엔드가 매달 기록하지 않게 하는 저장 규칙")
  class StoredColumns {

    @Test
    @DisplayName("매달 자동 기록하는 1~28일 설정은 납부일을 day_of_month 에 그대로 둔다")
    void basicScheduleKeepsDayOfMonth() {
      for (int day : new int[] {1, 28}) {
        RecurringExpense setting =
            register(RecurringExpenseSchedule.create(day, null, null, null), EFFECTIVE_FROM);

        assertThat(setting.getDayOfMonth()).isEqualTo(day);
        assertThat(setting.getScheduleDay()).isNull();
        assertThat(setting.schedule().payDay()).isEqualTo(day);
      }
    }

    @Test
    @DisplayName("29일 이후, 말일, 일부 달, 확인 방식 가운데 하나라도 있으면 day_of_month 를 0 으로 둔다")
    void otherSchedulesHideDayOfMonth() {
      for (RecurringExpenseSchedule schedule :
          List.of(
              RecurringExpenseSchedule.create(29, null, null, null),
              RecurringExpenseSchedule.create(31, null, null, null),
              RecurringExpenseSchedule.create(null, true, null, null),
              RecurringExpenseSchedule.create(15, null, List.of(6, 12), null),
              RecurringExpenseSchedule.create(15, null, null, CONFIRM))) {
        RecurringExpense setting = register(schedule, EFFECTIVE_FROM);

        assertThat(setting.getDayOfMonth()).isZero();
        assertThat(setting.getScheduleDay()).isEqualTo(schedule.payDay());
        assertThat(setting.schedule()).isEqualTo(schedule);
      }
    }

    @Test
    @DisplayName("매달 자동 기록으로 되돌리면 납부일이 day_of_month 로 돌아온다")
    void returningToMonthlyRestoresDayOfMonth() {
      RecurringExpense setting =
          register(
              RecurringExpenseSchedule.create(15, null, List.of(6, 12), CONFIRM), EFFECTIVE_FROM);

      setting.update(null, null, null, MONTHLY_15, EFFECTIVE_FROM.plusDays(1));

      assertThat(setting.getDayOfMonth()).isEqualTo(15);
      assertThat(setting.getScheduleDay()).isNull();
    }

    @Test
    @DisplayName("이전 백엔드가 납부일을 적은 연간 설정은 값을 바꾸지 않고 저장해도 day_of_month 가 0 으로 돌아온다")
    void savingAgainHidesDayWrittenByPreviousVersion() {
      RecurringExpense setting =
          RecurringExpense.builder()
              .dayOfMonth(15)
              .scheduleDay(30)
              .payMonths(1 << 5)
              .effectiveFrom(EFFECTIVE_FROM)
              .build();
      RecurringExpenseSchedule stored = setting.schedule();
      assertThat(stored).isEqualTo(RecurringExpenseSchedule.create(15, null, List.of(6), AUTO));

      setting.update(null, "이름만 수정", null, stored, EFFECTIVE_FROM.plusDays(10));

      assertThat(setting.getDayOfMonth()).isZero();
      assertThat(setting.getScheduleDay()).isEqualTo(15);
      assertThat(setting.getEffectiveFrom()).isEqualTo(EFFECTIVE_FROM);
    }
  }

  @Test
  @DisplayName("일정이나 기록 방식의 값이 바뀐 때만 적용 시작일을 옮기고 예정 알림 표시를 지운다")
  void movesEffectiveDateOnlyWhenScheduleChanges() {
    RecurringExpense setting =
        RecurringExpense.builder()
            .dayOfMonth(15)
            .effectiveFrom(EFFECTIVE_FROM)
            .dueNotifiedMonth("2026-05")
            .dueNotifiedOn(LocalDate.of(2026, 5, 8))
            .build();
    LocalDate tomorrow = LocalDate.of(2026, 5, 21);

    setting.update(null, "새 이름", BigDecimal.TEN, MONTHLY_15, tomorrow);
    assertThat(setting.getEffectiveFrom()).isEqualTo(EFFECTIVE_FROM);
    assertThat(setting.getDueNotifiedMonth()).isEqualTo("2026-05");

    setting.update(null, null, null, MONTHLY_15.change(null, null, null, CONFIRM), tomorrow);
    assertThat(setting.getEffectiveFrom()).isEqualTo(tomorrow);
    assertThat(setting.getDueNotifiedMonth()).isNull();
    assertThat(setting.getDueNotifiedOn()).isNull();
  }

  @ParameterizedTest(name = "오늘 {0}: {1} 건 확인 대기 {2}")
  @CsvSource({
    "2026-12-26, 2027-01, false",
    "2026-12-27, 2027-01, true",
    "2027-01-03, 2027-01, true",
    "2027-02-28, 2027-01, true",
    "2027-03-01, 2027-01, false",
  })
  @DisplayName("1월 3일 건은 전년 12월 27일부터 다음 달 말일까지 확인을 기다린다")
  void awaitsConfirmationAcrossYearEnd(LocalDate today, YearMonth month, boolean expected) {
    RecurringExpense setting =
        register(RecurringExpenseSchedule.create(3, null, List.of(1), CONFIRM), EFFECTIVE_FROM);

    assertThat(setting.awaitsConfirmation(month, today)).isEqualTo(expected);
  }

  @Test
  @DisplayName("자동 기록 설정과 적용 시작일 앞의 예정일은 확인을 기다리지 않는다")
  void doesNotAwaitForAutoOrBeforeEffectiveDate() {
    LocalDate today = LocalDate.of(2026, 5, 20);
    YearMonth may = YearMonth.of(2026, 5);

    assertThat(register(MONTHLY_15, EFFECTIVE_FROM).awaitsConfirmation(may, today)).isFalse();
    RecurringExpense changedToday =
        register(MONTHLY_15.change(null, null, null, CONFIRM), today.plusDays(1));
    assertThat(changedToday.awaitsConfirmation(may, today)).isFalse();
    assertThat(changedToday.statusIn(may, today, false, today))
        .isEqualTo(RecurringExpenseMonthStatus.NOT_APPLIED);
  }

  @ParameterizedTest(name = "오늘 {0}: {1} 건 예정 알림 {2}")
  @CsvSource({
    "2026-12-26, 2027-01, false",
    "2026-12-27, 2027-01, true",
    "2027-01-03, 2027-01, true",
    "2027-01-04, 2027-01, false",
    "2026-12-27, 2026-12, false",
  })
  @DisplayName("1월 3일 건은 전년 12월 27일부터 예정일까지 알릴 수 있다")
  void needsDueNoticeAcrossYearEnd(LocalDate today, YearMonth month, boolean expected) {
    for (RecurringExpenseSchedule schedule :
        List.of(
            RecurringExpenseSchedule.create(3, null, List.of(1), AUTO),
            RecurringExpenseSchedule.create(3, null, List.of(1), CONFIRM))) {
      assertThat(register(schedule, EFFECTIVE_FROM).needsDueNotice(month, today))
          .isEqualTo(expected);
    }
  }

  @ParameterizedTest(name = "{1} 말일 건은 {0} 부터")
  @CsvSource({"2027-02-21, 2027-02", "2028-02-22, 2028-02", "2026-06-23, 2026-06"})
  @DisplayName("말일 설정의 예정 알림은 그 달의 마지막 날에서 7일을 센다")
  void dueNoticeCountsFromLastDayOfMonth(LocalDate firstDay, YearMonth month) {
    RecurringExpense setting =
        register(RecurringExpenseSchedule.create(null, true, null, CONFIRM), EFFECTIVE_FROM);

    assertThat(setting.needsDueNotice(month, firstDay.minusDays(1))).isFalse();
    assertThat(setting.needsDueNotice(month, firstDay)).isTrue();
  }

  @Test
  @DisplayName("매달 자동 기록하는 설정, 적용 시작일 앞의 예정일, 이미 알린 달은 예정 알림을 보내지 않는다")
  void doesNotNeedDueNotice() {
    LocalDate today = LocalDate.of(2026, 5, 10);
    YearMonth may = YearMonth.of(2026, 5);
    RecurringExpenseSchedule confirm = MONTHLY_15.change(null, null, null, CONFIRM);

    assertThat(register(MONTHLY_15, EFFECTIVE_FROM).needsDueNotice(may, today)).isFalse();
    assertThat(register(MONTHLY_15, null).needsDueNotice(may, today)).isFalse();
    assertThat(register(confirm, LocalDate.of(2026, 5, 16)).needsDueNotice(may, today)).isFalse();

    RecurringExpense setting = register(confirm, EFFECTIVE_FROM);
    assertThat(setting.needsDueNotice(may, today)).isTrue();
    setting.markDueNotified(may, today);
    assertThat(setting.needsDueNotice(may, today)).isFalse();
    assertThat(setting.needsDueNotice(YearMonth.of(2026, 6), LocalDate.of(2026, 6, 8))).isTrue();
  }

  @Test
  @DisplayName("적용 시작일이 없는 설정은 예정일 당일에만, 있는 설정은 같은 달의 지난 예정일도 자동 기록한다")
  void autoRecordDateDependsOnEffectiveDate() {
    RecurringExpense legacy = register(MONTHLY_15, null);
    RecurringExpense current = register(MONTHLY_15, EFFECTIVE_FROM);
    LocalDate dueDate = LocalDate.of(2026, 5, 15);

    assertThat(legacy.autoRecordDate(dueDate)).isEqualTo(dueDate);
    assertThat(legacy.autoRecordDate(dueDate.plusDays(1))).isNull();
    assertThat(current.autoRecordDate(dueDate.minusDays(1))).isNull();
    assertThat(current.autoRecordDate(dueDate)).isEqualTo(dueDate);
    assertThat(current.autoRecordDate(LocalDate.of(2026, 5, 31))).isEqualTo(dueDate);
    assertThat(current.autoRecordDate(LocalDate.of(2026, 6, 1))).isNull();
  }

  private static RecurringExpense register(
      RecurringExpenseSchedule schedule, LocalDate effectiveFrom) {
    return RecurringExpense.register(
        CustomUuid.generate(),
        CustomUuid.generate().getValue(),
        CustomUuid.generate(),
        "자동차세",
        new BigDecimal("150000"),
        schedule,
        effectiveFrom);
  }
}
