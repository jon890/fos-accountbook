package com.bifos.accountbook.recurring.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bifos.accountbook.category.application.service.CategoryService;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.dashboard.application.service.DashboardService;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.entity.FamilyMember;
import com.bifos.accountbook.family.domain.repository.FamilyMemberRepository;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.income.application.dto.CreateIncomeRequest;
import com.bifos.accountbook.income.application.dto.UpdateIncomeRequest;
import com.bifos.accountbook.income.application.service.IncomeService;
import com.bifos.accountbook.income.domain.entity.Income;
import com.bifos.accountbook.income.domain.repository.IncomeRepository;
import com.bifos.accountbook.income.domain.value.IncomeStatus;
import com.bifos.accountbook.notification.application.service.NotificationService;
import com.bifos.accountbook.notification.domain.entity.Notification;
import com.bifos.accountbook.notification.domain.repository.NotificationRepository;
import com.bifos.accountbook.notification.domain.value.NotificationType;
import com.bifos.accountbook.recurring.application.service.RecurringIncomeService.Settings;
import com.bifos.accountbook.recurring.domain.repository.RecurringIncomeRepository;
import com.bifos.accountbook.recurring.domain.repository.RecurringIncomeRunRepository;
import com.bifos.accountbook.recurring.domain.value.RecurringIncomeSchedule;
import com.bifos.accountbook.shared.TestFixturesSupport;
import com.bifos.accountbook.shared.utils.BusinessTime;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@DisplayName("반복 수입 자동 기록 통합 테스트")
@Import(RecurringIncomeGenerationIntegrationTest.ClockConfig.class)
class RecurringIncomeGenerationIntegrationTest extends TestFixturesSupport {

  private static final BigDecimal AMOUNT = new BigDecimal("3200000.00");

  @Autowired private MutableClock clock;
  @Autowired private RecurringIncomeScheduler scheduler;
  @Autowired private RecurringIncomeGenerator generator;
  @Autowired private RecurringIncomeService service;
  @Autowired private RecurringIncomeRepository repository;
  @Autowired private RecurringIncomeRunRepository runRepository;
  @Autowired private IncomeService incomeService;
  @Autowired private IncomeRepository incomeRepository;
  @Autowired private DashboardService dashboardService;
  @Autowired private CategoryService categoryService;
  @Autowired private CategoryRepository categoryRepository;
  @Autowired private FamilyRepository familyRepository;
  @Autowired private FamilyMemberRepository familyMemberRepository;
  @Autowired private NotificationRepository notificationRepository;
  @Autowired private NotificationService notificationService;
  @Autowired private TransactionTemplate transactionTemplate;
  @Autowired private JdbcTemplate jdbcTemplate;

  private User owner;
  private Family family;
  private Category salary;

  @BeforeEach
  void setUpFamily() {
    clock.setKoreanDateTime(LocalDate.of(2026, 3, 10).atTime(9, 0));
    owner = fixtures.users.user().build();
    family = fixtures.families.family().owner(owner).build();
    categoryService.createDefaultCategoriesForFamily(family.getUuid());
    salary = fixtures.categories.category(family).name("급여").type(CategoryType.INCOME).build();
  }

  @Test
  @DisplayName("저장한 날은 기록하지 않고 다음 예정일부터 예정일 자정으로 기록한다")
  void startsFromNextScheduledDate() {
    at(2026, 3, 25);
    final CustomUuid uuid = createSalary(new RecurringIncomeSchedule(25));
    assertThat(scheduler.runOnce()).isZero();
    assertThat(incomesIn(2026, 3)).isEmpty();

    at(2026, 4, 25);
    assertThat(scheduler.runOnce()).isEqualTo(1);
    Income recorded = incomesIn(2026, 4).getFirst();
    assertThat(recorded.getDate()).isEqualTo(LocalDate.of(2026, 4, 25).atStartOfDay());
    assertThat(recorded.getAmount()).isEqualByComparingTo(AMOUNT);
    assertThat(recorded.getCategoryUuid()).isEqualTo(salary.getUuid());
    assertThat(recorded.getDescription()).isEqualTo("월급");
    assertThat(recorded.getUserUuid()).isEqualTo(owner.getUuid());
    assertThat(runRepository.existsByRecurringIncomeUuidAndYearMonth(uuid, YearMonth.of(2026, 4)))
        .isTrue();
  }

  @Test
  @DisplayName("예정일을 놓치면 같은 달에는 원래 예정일로 보충하고 달이 넘어가면 지난달을 만들지 않는다")
  void retriesWithinTheSameMonthOnly() {
    createSalary(new RecurringIncomeSchedule(25));

    at(2026, 3, 26);
    assertThat(scheduler.runOnce()).isEqualTo(1);
    assertThat(incomesIn(2026, 3))
        .extracting(Income::getDate)
        .containsExactly(LocalDate.of(2026, 3, 25).atStartOfDay());

    at(2026, 5, 1);
    assertThat(scheduler.runOnce()).isZero();
    assertThat(incomesIn(2026, 4)).isEmpty();
  }

  @Test
  @DisplayName("업무 날짜는 한국 시간으로 판정한다")
  void usesKoreanBusinessDate() {
    createSalary(new RecurringIncomeSchedule(26));

    clock.setInstant(Instant.parse("2026-03-25T14:59:00Z"));
    assertThat(scheduler.runOnce()).isZero();

    clock.setInstant(Instant.parse("2026-03-25T15:00:00Z"));
    assertThat(scheduler.runOnce()).isEqualTo(1);
    assertThat(incomesIn(2026, 3).getFirst().getDate())
        .isEqualTo(LocalDate.of(2026, 3, 26).atStartOfDay());
  }

  @Test
  @DisplayName("31일과 말일 설정은 짧은 달의 실제 말일에 기록한다")
  void recordsOnActualLastDayOfShortMonth() {
    createSalary(new RecurringIncomeSchedule(31));
    createSalary(RecurringIncomeSchedule.lastDay());

    at(2027, 2, 28);
    assertThat(scheduler.runOnce()).isEqualTo(2);
    assertThat(incomesIn(2027, 2))
        .extracting(Income::getDate)
        .containsOnly(LocalDate.of(2027, 2, 28).atStartOfDay());
  }

  @Test
  @DisplayName("재실행과 동시 실행에도 설정마다 한 달에 한 건만 기록한다")
  void recordsOncePerMonthEvenWhenRunConcurrently() throws Exception {
    createSalary(new RecurringIncomeSchedule(25));
    at(2026, 3, 25);

    try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
      CountDownLatch start = new CountDownLatch(1);
      Future<Integer> first = executor.submit(() -> awaitAndRun(start));
      Future<Integer> second = executor.submit(() -> awaitAndRun(start));
      start.countDown();
      assertThat(first.get(10, TimeUnit.SECONDS) + second.get(10, TimeUnit.SECONDS)).isEqualTo(1);
    }
    assertThat(scheduler.runOnce()).isZero();
    assertThat(incomesIn(2026, 3)).hasSize(1);
  }

  @Test
  @DisplayName("직접 적은 같은 수입과 별개로 기록하고 자동 건을 지워도 그달에는 다시 만들지 않는다")
  void keepsManualIncomeSeparateAndDoesNotRecreateDeletedRecord() {
    final CustomUuid uuid = createSalary(new RecurringIncomeSchedule(25));
    at(2026, 3, 25);
    incomeService.createIncome(
        owner.getUuid(),
        family.getUuid(),
        CreateIncomeRequest.builder()
            .categoryUuid(salary.getUuid().getValue())
            .amount(AMOUNT)
            .description("월급")
            .date(LocalDate.of(2026, 3, 25).atStartOfDay())
            .build());

    assertThat(scheduler.runOnce()).isEqualTo(1);
    assertThat(incomesIn(2026, 3)).hasSize(2);
    assertThat(
            dashboardService
                .getMonthlyStats(owner.getUuid(), family.getUuid(), 2026, 3)
                .getMonthlyIncome())
        .isEqualByComparingTo(AMOUNT.multiply(BigDecimal.TWO));

    Income automatic =
        incomesIn(2026, 3).stream()
            .max((a, b) -> a.getId().compareTo(b.getId())) // 직접 적은 건보다 나중에 기록됐다
            .orElseThrow();
    incomeService.deleteIncome(owner.getUuid(), family.getUuid(), automatic.getUuid());

    assertThat(scheduler.runOnce()).isZero();
    assertThat(incomesIn(2026, 3)).hasSize(1);
    assertThat(service.getAll(owner.getUuid(), family.getUuid(), YearMonth.of(2026, 3)))
        .singleElement()
        .satisfies(info -> assertThat(info.uuid()).isEqualTo(uuid.getValue()))
        .satisfies(info -> assertThat(info.processedForMonth()).isTrue());
  }

  @Test
  @DisplayName("자동 기록을 직접 고쳐도 다음 달에는 설정 금액으로 기록한다")
  void nextMonthUsesSettingAmountAfterEditingRecordedIncome() {
    createSalary(new RecurringIncomeSchedule(25));
    at(2026, 3, 25);
    scheduler.runOnce();
    Income march = incomesIn(2026, 3).getFirst();
    incomeService.updateIncome(
        owner.getUuid(),
        family.getUuid(),
        march.getUuid(),
        UpdateIncomeRequest.builder().amount(new BigDecimal("3000000")).build());

    at(2026, 4, 25);
    scheduler.runOnce();
    assertThat(incomesIn(2026, 3).getFirst().getAmount()).isEqualByComparingTo("3000000");
    assertThat(incomesIn(2026, 4).getFirst().getAmount()).isEqualByComparingTo(AMOUNT);
  }

  @Test
  @DisplayName("금액 수정은 아직 기록하지 않은 건부터, 일정 수정은 다음 날 이후 새 예정일부터 반영한다")
  void appliesSettingChangesToUnrecordedRunsOnly() {
    CustomUuid amountChanged = createSalary(new RecurringIncomeSchedule(25));
    CustomUuid dayChanged = createSalary(new RecurringIncomeSchedule(25));

    at(2026, 3, 26);
    service.update(
        owner.getUuid(),
        family.getUuid(),
        amountChanged,
        new Settings(null, null, new BigDecimal("2000"), null));
    service.update(
        owner.getUuid(),
        family.getUuid(),
        dayChanged,
        new Settings(null, null, null, new RecurringIncomeSchedule(24)));
    assertThat(scheduler.runOnce()).isEqualTo(1);
    Income march = incomesIn(2026, 3).getFirst();
    assertThat(march.getAmount()).isEqualByComparingTo("2000");
    assertThat(march.getDate()).isEqualTo(LocalDate.of(2026, 3, 25).atStartOfDay());

    service.update(
        owner.getUuid(),
        family.getUuid(),
        amountChanged,
        new Settings(null, null, new BigDecimal("9999"), new RecurringIncomeSchedule(1)));
    assertThat(incomesIn(2026, 3).getFirst().getAmount()).isEqualByComparingTo("2000");
    assertThat(incomesIn(2026, 3).getFirst().getDate())
        .isEqualTo(LocalDate.of(2026, 3, 25).atStartOfDay());

    at(2026, 4, 24);
    scheduler.runOnce();
    assertThat(incomesIn(2026, 4))
        .extracting(Income::getDate)
        .contains(LocalDate.of(2026, 4, 24).atStartOfDay());
  }

  @Test
  @DisplayName("종료하면 다음 달부터 기록하지 않고 기존 수입은 남긴다")
  void stopsAfterEndingAndKeepsRecordedIncome() {
    CustomUuid uuid = createSalary(new RecurringIncomeSchedule(25));
    at(2026, 3, 25);
    scheduler.runOnce();
    service.end(owner.getUuid(), family.getUuid(), uuid);

    at(2026, 4, 25);
    assertThat(scheduler.runOnce()).isZero();
    assertThat(incomesIn(2026, 3)).hasSize(1);
    assertThat(incomesIn(2026, 4)).isEmpty();
  }

  @Test
  @DisplayName("연결 카테고리를 지우면 기본 수입 카테고리로 계속 기록한다")
  void recordsWithDefaultIncomeCategoryAfterCategoryDeletion() {
    createSalary(new RecurringIncomeSchedule(25));
    categoryService.deleteCategory(owner.getUuid(), family.getUuid(), salary.getUuid().getValue());

    at(2026, 3, 25);
    assertThat(scheduler.runOnce()).isEqualTo(1);
    assertThat(incomesIn(2026, 3).getFirst().getCategoryUuid()).isEqualTo(defaultIncomeUuid());
  }

  @Test
  @DisplayName("같은 날 보충과 당일 건은 활성 구성원마다 알림 하나의 건수로 묶고 읽음 상태를 보존한다")
  void groupsSameDayRecordsIntoOneNotificationPerActiveMember() throws Exception {
    User member = fixtures.users.user().build();
    familyMemberRepository.save(
        FamilyMember.builder().familyUuid(family.getUuid()).userUuid(member.getUuid()).build());
    User leaver = fixtures.users.user().build();
    FamilyMember leaving =
        familyMemberRepository.save(
            FamilyMember.builder().familyUuid(family.getUuid()).userUuid(leaver.getUuid()).build());
    leaving.leave();
    familyMemberRepository.save(leaving);
    CustomUuid missed = createSalary(new RecurringIncomeSchedule(25));
    CustomUuid today = createSalary(new RecurringIncomeSchedule(26));

    at(2026, 3, 26);
    assertThat(generator.generate(family.getUuid(), missed)).isTrue();
    String ownerNotification =
        dailyNotifications().stream()
            .filter(n -> n.getUserUuid().equals(owner.getUuid()))
            .findFirst()
            .orElseThrow()
            .getNotificationUuid()
            .getValue();

    // 읽음 처리가 알림을 읽은 뒤 생성기가 건수를 갱신·커밋하고, 그다음 읽음 처리가 커밋한다
    try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
      transactionTemplate.executeWithoutResult(
          tx -> {
            notificationService.markAsRead(owner.getUuid(), family.getUuid(), ownerNotification);
            try {
              assertThat(
                      executor
                          .submit(() -> generator.generate(family.getUuid(), today))
                          .get(10, TimeUnit.SECONDS))
                  .isTrue();
            } catch (Exception error) {
              throw new IllegalStateException(error);
            }
          });
    }

    List<Notification> notifications = dailyNotifications();
    assertThat(notifications)
        .extracting(Notification::getUserUuid)
        .containsExactlyInAnyOrder(owner.getUuid(), member.getUuid());
    assertThat(notifications)
        .allSatisfy(
            n -> {
              assertThat(n.getMessage())
                  .contains("2건")
                  .doesNotContain("월급")
                  .doesNotContain("3,200,000");
              assertThat(n.getProcessedDate()).isEqualTo(LocalDate.of(2026, 3, 26));
              assertThat(n.getYearMonth()).isEqualTo("2026-03");
            });
    assertThat(notifications)
        .filteredOn(n -> n.getUserUuid().equals(owner.getUuid()))
        .singleElement()
        .satisfies(n -> assertThat(n.getIsRead()).isTrue());
    assertThat(notifications)
        .filteredOn(n -> n.getUserUuid().equals(member.getUuid()))
        .singleElement()
        .satisfies(n -> assertThat(n.getIsRead()).isFalse());
  }

  @Test
  @DisplayName("뒤 구성원의 알림 저장이 DB 에서 실패하면 수입·처리 이력·앞 구성원 알림이 함께 롤백되고 다음 실행에서 기록한다")
  void rollsBackTogetherWhenNotificationFails() {
    User member = fixtures.users.user().build();
    familyMemberRepository.save(
        FamilyMember.builder().familyUuid(family.getUuid()).userUuid(member.getUuid()).build());
    final CustomUuid uuid = createSalary(new RecurringIncomeSchedule(25));
    // 생성기는 이 순서로 구성원 알림을 저장하므로 마지막 구성원에서 실패하면 앞 구성원 알림은 이미 저장된 뒤다
    List<FamilyMember> members = familyMemberRepository.findAllActiveByFamilyUuid(family.getUuid());
    assertThat(members).hasSize(2);
    String failingUser = members.getLast().getUserUuid().getValue();
    at(2026, 3, 25);

    jdbcTemplate.execute(
        "ALTER TABLE notifications ADD CONSTRAINT chk_test_notification_failure "
            + "CHECK (user_uuid IS NULL OR user_uuid <> '"
            + failingUser
            + "')");
    try {
      assertThat(scheduler.runOnce()).isZero();
    } finally {
      jdbcTemplate.execute(
          "ALTER TABLE notifications DROP CONSTRAINT chk_test_notification_failure");
    }

    assertThat(incomesIn(2026, 3)).isEmpty();
    assertThat(runRepository.existsByRecurringIncomeUuidAndYearMonth(uuid, YearMonth.of(2026, 3)))
        .isFalse();
    assertThat(dailyNotifications()).isEmpty();

    assertThat(scheduler.runOnce()).isEqualTo(1);
    assertThat(incomesIn(2026, 3)).hasSize(1);
    assertThat(dailyNotifications()).hasSize(2);
  }

  @Test
  @DisplayName("생성이 가족 잠금을 기다리는 동안 종료가 커밋되면 기록하지 않는다")
  void endCommittedWhileWaitingForLockStopsRecording() throws Exception {
    CustomUuid uuid = createSalary(new RecurringIncomeSchedule(25));
    at(2026, 3, 26);

    boolean recorded =
        generateWhileFamilyLocked(uuid, () -> service.end(owner.getUuid(), family.getUuid(), uuid));

    assertThat(recorded).isFalse();
    assertThat(incomesIn(2026, 3)).isEmpty();
  }

  @Test
  @DisplayName("생성이 가족 잠금을 기다리는 동안 금액 수정이 커밋되면 새 금액으로 기록한다")
  void amountChangeCommittedWhileWaitingForLockIsUsed() throws Exception {
    CustomUuid uuid = createSalary(new RecurringIncomeSchedule(25));
    at(2026, 3, 26);

    boolean recorded =
        generateWhileFamilyLocked(
            uuid,
            () ->
                service.update(
                    owner.getUuid(),
                    family.getUuid(),
                    uuid,
                    new Settings(null, null, new BigDecimal("1500"), null)));

    assertThat(recorded).isTrue();
    assertThat(incomesIn(2026, 3).getFirst().getAmount()).isEqualByComparingTo("1500");
  }

  @Test
  @DisplayName("생성이 가족 잠금을 기다리는 동안 카테고리 삭제가 커밋되면 기본 수입 카테고리로 기록한다")
  void categoryDeletionCommittedWhileWaitingForLockMovesRecord() throws Exception {
    CustomUuid uuid = createSalary(new RecurringIncomeSchedule(25));
    at(2026, 3, 26);

    boolean recorded =
        generateWhileFamilyLocked(
            uuid,
            () ->
                categoryService.deleteCategory(
                    owner.getUuid(), family.getUuid(), salary.getUuid().getValue()));

    assertThat(recorded).isTrue();
    assertThat(incomesIn(2026, 3).getFirst().getCategoryUuid()).isEqualTo(defaultIncomeUuid());
  }

  @Test
  @DisplayName("스위치를 끄면 새벽 실행과 기동 직후 실행이 기록하지 않는다")
  void disabledSwitchSkipsScheduledEntries() {
    createSalary(new RecurringIncomeSchedule(25));
    at(2026, 3, 25);
    RecurringIncomeScheduler disabled = new RecurringIncomeScheduler(repository, generator, false);

    disabled.runDaily();
    disabled.runAfterStartup();

    assertThat(incomesIn(2026, 3)).isEmpty();
  }

  private boolean generateWhileFamilyLocked(CustomUuid uuid, Runnable change) throws Exception {
    try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
      CountDownLatch started = new CountDownLatch(1);
      AtomicReference<Future<Boolean>> pending = new AtomicReference<>();
      transactionTemplate.executeWithoutResult(
          tx -> {
            familyRepository.lockActiveByUuid(family.getUuid()).orElseThrow();
            pending.set(
                executor.submit(
                    () -> {
                      started.countDown();
                      return generator.generate(family.getUuid(), uuid);
                    }));
            try {
              assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException error) {
              Thread.currentThread().interrupt();
              throw new IllegalStateException(error);
            }
            assertThatThrownBy(() -> pending.get().get(250, TimeUnit.MILLISECONDS))
                .isInstanceOf(TimeoutException.class);
            change.run();
          });
      return pending.get().get(10, TimeUnit.SECONDS);
    }
  }

  private int awaitAndRun(CountDownLatch start) throws InterruptedException {
    start.await(5, TimeUnit.SECONDS);
    return scheduler.runOnce();
  }

  private CustomUuid createSalary(RecurringIncomeSchedule schedule) {
    var info =
        service.create(
            owner.getUuid(),
            family.getUuid(),
            new Settings(salary.getUuid(), "월급", AMOUNT, schedule));
    return CustomUuid.from(info.uuid());
  }

  private void at(int year, int month, int day) {
    clock.setKoreanDateTime(LocalDate.of(year, month, day).atTime(9, 0));
  }

  private List<Income> incomesIn(int year, int month) {
    YearMonth target = YearMonth.of(year, month);
    return incomeRepository
        .findByFamilyUuidAndDateBetween(
            family.getUuid(),
            target.atDay(1).atStartOfDay(),
            target.atEndOfMonth().atTime(23, 59, 59))
        .stream()
        .filter(income -> income.getStatus() == IncomeStatus.ACTIVE)
        .toList();
  }

  private List<Notification> dailyNotifications() {
    return notificationRepository.findByFamilyAndType(
        family.getUuid(), NotificationType.RECURRING_INCOME_CREATED);
  }

  private CustomUuid defaultIncomeUuid() {
    return categoryRepository
        .getDefaultCategoryByFamily(family.getUuid(), CategoryType.INCOME)
        .orElseThrow()
        .getUuid();
  }

  /** 테스트가 시각을 옮길 수 있는 Clock. withZone 으로 만든 Clock 도 같은 시각을 본다. */
  static final class MutableClock extends Clock {

    private final AtomicReference<Instant> instant;
    private final ZoneId zone;

    MutableClock(AtomicReference<Instant> instant, ZoneId zone) {
      this.instant = instant;
      this.zone = zone;
    }

    void setInstant(Instant value) {
      instant.set(value);
    }

    void setKoreanDateTime(LocalDateTime dateTime) {
      instant.set(dateTime.atZone(BusinessTime.ZONE).toInstant());
    }

    @Override
    public ZoneId getZone() {
      return zone;
    }

    @Override
    public Clock withZone(ZoneId newZone) {
      return new MutableClock(instant, newZone);
    }

    @Override
    public Instant instant() {
      return instant.get();
    }
  }

  @TestConfiguration
  static class ClockConfig {

    @Bean
    @Primary
    MutableClock mutableClock() {
      return new MutableClock(new AtomicReference<>(Instant.now()), ZoneId.of("UTC"));
    }
  }
}
