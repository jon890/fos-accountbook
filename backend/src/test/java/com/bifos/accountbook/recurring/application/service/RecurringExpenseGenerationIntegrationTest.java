package com.bifos.accountbook.recurring.application.service;

import static com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode.AUTO;
import static com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode.CONFIRM;
import static org.assertj.core.api.Assertions.assertThat;

import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.expense.application.service.ExpenseService;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.recurring.application.dto.RecurringExpenseDto;
import com.bifos.accountbook.recurring.domain.entity.RecurringExpense;
import com.bifos.accountbook.recurring.domain.repository.RecurringExpenseRepository;
import com.bifos.accountbook.shared.MutableClock;
import com.bifos.accountbook.shared.TestFixturesSupport;
import com.bifos.accountbook.shared.utils.BusinessTime;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

/** 서버 시계를 UTC 로 두어 업무 날짜를 한국 시간으로 정하는지도 함께 본다. */
@DisplayName("납부 주기에 따른 반복 지출 자동 기록 통합 테스트")
@Import(RecurringExpenseGenerationIntegrationTest.UtcClockConfig.class)
class RecurringExpenseGenerationIntegrationTest extends TestFixturesSupport {

  private static final BigDecimal AMOUNT = new BigDecimal("150000");

  @Autowired private MutableClock clock;
  @Autowired private RecurringExpenseScheduler scheduler;
  @Autowired private RecurringExpenseGenerator generator;
  @Autowired private RecurringExpenseDueNotifier dueNotifier;
  @Autowired private RecurringExpenseService service;
  @Autowired private RecurringExpenseRepository repository;
  @Autowired private ExpenseService expenseService;
  @Autowired private ApplicationEventPublisher eventPublisher;
  @Autowired private JdbcTemplate jdbcTemplate;

  private User owner;
  private Family family;
  private Category category;

  @BeforeEach
  void setUpFamily() {
    at(LocalDate.of(2026, 5, 1));
    owner = fixtures.getDefaultUser();
    family = fixtures.getDefaultFamily();
    category = fixtures.getDefaultCategory();
  }

  @Test
  @DisplayName("6월과 12월로 등록하면 그 두 달의 납부일에만 기록한다")
  void recordsOnlyInPayMonths() {
    CustomUuid carTax = create(setting().dayOfMonth(15).payMonths(List.of(6, 12)));

    for (int month = 5; month <= 12; month++) {
      runOn(LocalDate.of(2026, month, 15));
    }

    assertThat(recordedDates(carTax))
        .containsExactly(LocalDate.of(2026, 6, 15), LocalDate.of(2026, 12, 15));
  }

  @Test
  @DisplayName("31일과 말일 설정은 짧은 달의 마지막 날로 기록한다")
  void recordsOnLastDayOfShortMonth() {
    final CustomUuid day31 = create(setting().dayOfMonth(31));
    final CustomUuid lastDay = create(setting().lastDay(true));

    runOn(LocalDate.of(2026, 6, 29));
    runOn(LocalDate.of(2026, 6, 30));
    runOn(LocalDate.of(2027, 2, 28));
    runOn(LocalDate.of(2028, 2, 28));
    runOn(LocalDate.of(2028, 2, 29));

    assertThat(recordedDates(day31))
        .containsExactly(
            LocalDate.of(2026, 6, 30), LocalDate.of(2027, 2, 28), LocalDate.of(2028, 2, 29));
    assertThat(recordedDates(lastDay)).isEqualTo(recordedDates(day31));
  }

  @Test
  @DisplayName("25일 실행을 놓치고 26일에 기동하면 25일 지출이 생긴다")
  void catchesUpWithinTheSameMonthAfterStartup() {
    final CustomUuid uuid = create(setting().dayOfMonth(25));
    at(LocalDate.of(2026, 5, 26));

    enabledScheduler().runAfterStartup();
    enabledScheduler().runAfterStartup();

    assertThat(recordedDates(uuid)).containsExactly(LocalDate.of(2026, 5, 25));
  }

  @Test
  @DisplayName("다음 달에 복구하면 지난달 지출은 생기지 않는다")
  void doesNotCatchUpPreviousMonth() {
    CustomUuid uuid = create(setting().dayOfMonth(25));

    runOn(LocalDate.of(2026, 6, 1));

    assertThat(recordedDates(uuid)).isEmpty();
  }

  @Test
  @DisplayName("등록한 날이 납부일이어도 그날은 기록하지 않고 다음 납부 달부터 기록한다")
  void startsFromNextDueDateAfterRegistration() {
    at(LocalDate.of(2026, 5, 15));
    CustomUuid uuid = create(setting().dayOfMonth(15));

    runOn(LocalDate.of(2026, 5, 15));
    runOn(LocalDate.of(2026, 5, 16));
    assertThat(recordedDates(uuid)).isEmpty();

    runOn(LocalDate.of(2026, 6, 15));
    assertThat(recordedDates(uuid)).containsExactly(LocalDate.of(2026, 6, 15));
  }

  @Test
  @DisplayName("이 기능 전에 등록한 설정은 기동 직후와 지난 납부일에 기록하지 않고 납부일 새벽 실행에서만 기록한다")
  void legacySettingRunsOnlyOnDueDate() {
    CustomUuid legacy = legacySetting(15);

    at(LocalDate.of(2026, 5, 15));
    enabledScheduler().runAfterStartup();
    assertThat(recordedDates(legacy)).isEmpty();

    runOn(LocalDate.of(2026, 5, 16));
    assertThat(recordedDates(legacy)).isEmpty();

    runOn(LocalDate.of(2026, 6, 15));
    assertThat(recordedDates(legacy)).containsExactly(LocalDate.of(2026, 6, 15));
  }

  @Test
  @DisplayName("이 기능 전에 등록한 설정은 이름과 금액만 고치거나 같은 납부일을 다시 보내도 지난 납부일을 보충하지 않는다")
  void legacySettingStaysLegacyWithoutScheduleChange() {
    CustomUuid legacy = legacySetting(15);
    at(LocalDate.of(2026, 5, 16));

    update(
        legacy,
        RecurringExpenseDto.Update.builder()
            .name("새 이름")
            .amount(BigDecimal.TEN)
            .dayOfMonth(15)
            .lastDay(false)
            .recordMode(AUTO));
    runOn(LocalDate.of(2026, 5, 17));
    enabledScheduler().runAfterStartup();

    assertThat(find(legacy).getEffectiveFrom()).isNull();
    assertThat(find(legacy).getDayOfMonth()).isEqualTo(15);
    assertThat(recordedDates(legacy)).isEmpty();
  }

  @Test
  @DisplayName("이 기능 전에 등록한 설정도 납부일을 고치면 다음 날부터 새 규칙으로 놓친 날을 보충한다")
  void legacySettingAdoptsNewRuleAfterScheduleChange() {
    CustomUuid legacy = legacySetting(15);
    at(LocalDate.of(2026, 5, 16));

    update(legacy, RecurringExpenseDto.Update.builder().dayOfMonth(20));
    runOn(LocalDate.of(2026, 5, 22));

    assertThat(find(legacy).getEffectiveFrom()).isEqualTo("2026-05-17");
    assertThat(recordedDates(legacy)).containsExactly(LocalDate.of(2026, 5, 20));
  }

  @Test
  @DisplayName("20일에 납부일을 15일로 고치면 이미 기록한 지출은 그대로고 다음 달 15일부터 적용한다")
  void appliesChangedDayFromNextDueDate() {
    CustomUuid uuid = create(setting().dayOfMonth(18));
    runOn(LocalDate.of(2026, 5, 18));

    at(LocalDate.of(2026, 5, 20));
    update(uuid, RecurringExpenseDto.Update.builder().dayOfMonth(15).amount(BigDecimal.TEN));
    runOn(LocalDate.of(2026, 5, 21));
    assertThat(recordedDates(uuid)).containsExactly(LocalDate.of(2026, 5, 18));
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT amount FROM expenses WHERE recurring_expense_uuid = ?",
                BigDecimal.class,
                uuid.getValue()))
        .isEqualByComparingTo(AMOUNT);

    runOn(LocalDate.of(2026, 6, 15));
    assertThat(recordedDates(uuid))
        .containsExactly(LocalDate.of(2026, 5, 18), LocalDate.of(2026, 6, 15));
  }

  @Test
  @DisplayName("기록한 지출을 지워도 같은 달에 다시 만들지 않는다")
  void doesNotRecreateDeletedExpense() {
    CustomUuid uuid = create(setting().dayOfMonth(15));
    runOn(LocalDate.of(2026, 5, 15));
    String expenseUuid =
        jdbcTemplate.queryForObject(
            "SELECT uuid FROM expenses WHERE recurring_expense_uuid = ?",
            String.class,
            uuid.getValue());
    expenseService.deleteExpense(owner.getUuid(), family.getUuid(), CustomUuid.from(expenseUuid));

    runOn(LocalDate.of(2026, 5, 16));
    enabledScheduler().runAfterStartup();

    assertThat(recordedDates(uuid)).hasSize(1);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM expenses WHERE recurring_expense_uuid = ?"
                    + " AND status = 'ACTIVE'",
                Integer.class,
                uuid.getValue()))
        .isZero();
  }

  @Test
  @DisplayName("확인하고 기록하는 설정은 납부일이 지나도 자동으로 기록하지 않는다")
  void neverRecordsConfirmSetting() {
    final CustomUuid uuid = create(setting().dayOfMonth(15).recordMode(CONFIRM));

    runOn(LocalDate.of(2026, 5, 15));
    runOn(LocalDate.of(2026, 5, 31));
    runOn(LocalDate.of(2026, 6, 30));

    assertThat(recordedDates(uuid)).isEmpty();
  }

  @Test
  @DisplayName("확인 방식을 자동 기록으로 바꾸면 이미 지난 예정일은 기록하지 않고 다음 예정일부터 기록한다")
  void switchingToAutoSkipsPastDueDate() {
    CustomUuid uuid = create(setting().dayOfMonth(15).recordMode(CONFIRM));
    at(LocalDate.of(2026, 5, 20));

    update(uuid, RecurringExpenseDto.Update.builder().recordMode(AUTO));
    runOn(LocalDate.of(2026, 5, 21));
    assertThat(recordedDates(uuid)).isEmpty();

    runOn(LocalDate.of(2026, 6, 15));
    assertThat(recordedDates(uuid)).containsExactly(LocalDate.of(2026, 6, 15));
  }

  @Test
  @DisplayName("서버 시간대가 달라도 한국 시간 자정이 지나야 납부일로 본다")
  void usesKoreanMidnight() {
    CustomUuid uuid = create(setting().dayOfMonth(15));

    at(LocalDateTime.of(2026, 5, 14, 23, 59));
    scheduler.generateRecurringExpenses();
    assertThat(recordedDates(uuid)).isEmpty();

    at(LocalDateTime.of(2026, 5, 15, 0, 0));
    scheduler.generateRecurringExpenses();
    assertThat(recordedDates(uuid)).containsExactly(LocalDate.of(2026, 5, 15));
  }

  @Test
  @DisplayName("스위치를 끄면 새벽 실행과 기동 직후 실행이 기록하지 않는다")
  void disabledSwitchSkipsBothEntries() {
    final CustomUuid uuid = create(setting().dayOfMonth(15));
    at(LocalDate.of(2026, 5, 15));
    var disabled =
        new RecurringExpenseScheduler(
            repository, generator, dueNotifier, eventPublisher, false, false);

    disabled.runDaily();
    disabled.runAfterStartup();
    assertThat(recordedDates(uuid)).isEmpty();

    enabledScheduler().runDaily();
    assertThat(recordedDates(uuid)).hasSize(1);
  }

  @Test
  @DisplayName("이전 백엔드의 조회 조건에는 매달 자동 기록하는 1~28일 설정만 걸린다")
  void previousVersionSeesOnlyBasicSettings() {
    final CustomUuid monthly = create(setting().dayOfMonth(15));
    create(setting().dayOfMonth(15).payMonths(List.of(6, 12)));
    create(setting().dayOfMonth(15).recordMode(CONFIRM));
    create(setting().dayOfMonth(31));
    create(setting().lastDay(true));

    assertThat(
            jdbcTemplate.queryForList(
                "SELECT uuid FROM recurring_expenses WHERE status = 'ACTIVE'"
                    + " AND day_of_month BETWEEN 1 AND 31",
                String.class))
        .containsExactly(monthly.getValue());
  }

  @Test
  @DisplayName("이전 백엔드가 납부일을 고친 연간 설정은 이름만 저장해도 이전 백엔드가 기록하지 않는 값으로 돌아온다")
  void savingRestoresRowEditedByPreviousVersion() {
    CustomUuid uuid = create(setting().dayOfMonth(30).payMonths(List.of(6)));
    jdbcTemplate.update(
        "UPDATE recurring_expenses SET day_of_month = 20 WHERE uuid = ?", uuid.getValue());

    update(uuid, RecurringExpenseDto.Update.builder().name("새 이름"));

    assertThat(find(uuid).getDayOfMonth()).isZero();
    assertThat(find(uuid).getScheduleDay()).isEqualTo(20);
    assertThat(find(uuid).schedule().payMonths()).containsExactly(6);
  }

  private RecurringExpenseScheduler enabledScheduler() {
    return new RecurringExpenseScheduler(
        repository, generator, dueNotifier, eventPublisher, true, false);
  }

  private void runOn(LocalDate date) {
    at(date);
    scheduler.generateRecurringExpenses();
  }

  private void at(LocalDate date) {
    at(date.atTime(1, 0));
  }

  private void at(LocalDateTime koreanTime) {
    clock.setTo(
        LocalDateTime.ofInstant(koreanTime.atZone(BusinessTime.ZONE).toInstant(), ZoneOffset.UTC));
  }

  private RecurringExpenseDto.Create.CreateBuilder setting() {
    return RecurringExpenseDto.Create.builder()
        .categoryUuid(category.getUuid().getValue())
        .name("자동차세")
        .amount(AMOUNT);
  }

  private CustomUuid create(RecurringExpenseDto.Create.CreateBuilder setting) {
    return CustomUuid.from(
        service.create(owner.getUuid(), family.getUuid(), setting.build()).getUuid());
  }

  private CustomUuid legacySetting(int dayOfMonth) {
    return fixtures
        .recurringExpenses
        .recurringExpense(family, category)
        .user(owner)
        .dayOfMonth(dayOfMonth)
        .build()
        .getUuid();
  }

  private void update(CustomUuid uuid, RecurringExpenseDto.Update.UpdateBuilder change) {
    service.update(owner.getUuid(), family.getUuid(), uuid, change.build());
  }

  private RecurringExpense find(CustomUuid uuid) {
    return repository.findActiveByUuid(uuid).orElseThrow();
  }

  /** 지운 지출도 포함한다. */
  private List<LocalDate> recordedDates(CustomUuid uuid) {
    return jdbcTemplate
        .queryForList(
            "SELECT date FROM expenses WHERE recurring_expense_uuid = ? ORDER BY date",
            LocalDateTime.class,
            uuid.getValue())
        .stream()
        .map(LocalDateTime::toLocalDate)
        .toList();
  }

  @TestConfiguration
  static class UtcClockConfig {

    @Bean
    @Primary
    MutableClock utcMutableClock() {
      return new MutableClock(Instant.parse("2026-05-01T00:00:00Z"), ZoneOffset.UTC);
    }
  }
}
