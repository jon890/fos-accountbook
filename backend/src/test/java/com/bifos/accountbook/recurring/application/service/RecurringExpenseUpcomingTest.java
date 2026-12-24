package com.bifos.accountbook.recurring.application.service;

import static com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode.AUTO;
import static com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode.CONFIRM;
import static org.assertj.core.api.Assertions.assertThat;

import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.recurring.application.dto.UpcomingRecurringExpense;
import com.bifos.accountbook.recurring.domain.entity.RecurringExpense;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseSchedule;
import com.bifos.accountbook.shared.MutableClock;
import com.bifos.accountbook.shared.TestFixturesSupport;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

@DisplayName("앞으로 지출이 될 반복 지출 조회")
@Import(MutableClock.Config.class)
class RecurringExpenseUpcomingTest extends TestFixturesSupport {

  @Autowired private RecurringExpenseService recurringExpenseService;
  @Autowired private RecurringExpenseGenerator recurringExpenseGenerator;
  @Autowired private MutableClock clock;

  private Family family;
  private Category category;

  @BeforeEach
  void setUp() {
    family = fixtures.getDefaultFamily();
    category = fixtures.categories.category(family).name("구독").build();
  }

  @Test
  @DisplayName("이번 달과 다음 달에 자동으로 기록할 날을 준다")
  void givesScheduledDates() {
    clock.setTo(LocalDateTime.of(2026, 12, 31, 10, 0));
    setting("월초 구독", 1, AUTO, LocalDate.of(2026, 12, 2));
    setting("말일 구독", 31, AUTO, LocalDate.of(2026, 12, 2));

    assertThat(upcoming())
        .containsExactlyInAnyOrder(
            item("월초 구독", LocalDate.of(2027, 1, 1), false),
            item("말일 구독", LocalDate.of(2026, 12, 31), false),
            item("말일 구독", LocalDate.of(2027, 1, 31), false));
  }

  @Test
  @DisplayName("이번 달에 놓친 날은 보충할 것으로 주고, 기록한 뒤에는 주지 않는다")
  void givesMissedDateUntilRecorded() {
    clock.setTo(LocalDateTime.of(2026, 12, 10, 10, 0));
    RecurringExpense setting = setting("구독", 8, AUTO, LocalDate.of(2026, 11, 1));

    assertThat(upcoming()).contains(item("구독", LocalDate.of(2026, 12, 8), false));

    recurringExpenseGenerator.generate(family.getUuid(), setting.getUuid());

    assertThat(upcoming()).containsExactly(item("구독", LocalDate.of(2027, 1, 8), false));
  }

  @Test
  @DisplayName("확인을 기다리는 지난달과 이번 달 항목을 주고, 아직 확인할 때가 아닌 달은 주지 않는다")
  void givesAwaitingConfirmation() {
    clock.setTo(LocalDateTime.of(2026, 12, 10, 10, 0));
    setting("관리비", 9, CONFIRM, LocalDate.of(2026, 11, 1));

    assertThat(upcoming())
        .containsExactlyInAnyOrder(
            item("관리비", LocalDate.of(2026, 11, 9), true),
            item("관리비", LocalDate.of(2026, 12, 9), true));
  }

  private List<UpcomingRecurringExpense> upcoming() {
    return recurringExpenseService.findUpcoming(family.getUuid()).stream()
        .map(
            found ->
                new UpcomingRecurringExpense(
                    found.name(),
                    found.dueDate(),
                    found.amount().setScale(0),
                    found.awaitingConfirmation()))
        .toList();
  }

  private static UpcomingRecurringExpense item(String name, LocalDate dueDate, boolean awaiting) {
    return new UpcomingRecurringExpense(name, dueDate, new BigDecimal("17000"), awaiting);
  }

  private RecurringExpense setting(
      String name, int day, RecurringExpenseRecordMode mode, LocalDate effectiveFrom) {
    return fixtures
        .recurringExpenses
        .recurringExpense(family, category)
        .name(name)
        .amount(new BigDecimal("17000"))
        .schedule(RecurringExpenseSchedule.create(day, null, null, mode), effectiveFrom)
        .build();
  }
}
