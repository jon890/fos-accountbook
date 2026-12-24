package com.bifos.accountbook.recurring.application.service;

import static com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode.CONFIRM;
import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.expense.application.dto.ExpenseResponse;
import com.bifos.accountbook.expense.application.service.ExpenseService;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.entity.FamilyMember;
import com.bifos.accountbook.family.domain.repository.FamilyMemberRepository;
import com.bifos.accountbook.family.domain.value.FamilyMemberStatus;
import com.bifos.accountbook.notification.application.service.NotificationService;
import com.bifos.accountbook.notification.domain.entity.Notification;
import com.bifos.accountbook.notification.domain.repository.NotificationRepository;
import com.bifos.accountbook.notification.domain.value.NotificationType;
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
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

/** 서버 시계를 UTC 로 두어 보내는 날을 한국 시간으로 정하는지도 함께 본다. */
@DisplayName("고정비 납부 예정 알림 통합 테스트")
@Import(RecurringExpenseDueNoticeIntegrationTest.UtcClockConfig.class)
class RecurringExpenseDueNoticeIntegrationTest extends TestFixturesSupport {

  private static final BigDecimal AMOUNT = new BigDecimal("155610");
  private static final LocalDate DEC_27 = LocalDate.of(2026, 12, 27);
  private static final YearMonth JANUARY = YearMonth.of(2027, 1);

  @Autowired private MutableClock clock;
  @Autowired private RecurringExpenseGenerator generator;
  @Autowired private RecurringExpenseDueNotifier dueNotifier;
  @Autowired private RecurringExpenseService service;
  @Autowired private RecurringExpenseRepository repository;
  @Autowired private ExpenseService expenseService;
  @Autowired private NotificationService notificationService;
  @Autowired private NotificationRepository notificationRepository;
  @Autowired private FamilyMemberRepository familyMemberRepository;
  @Autowired private ApplicationEventPublisher eventPublisher;
  @Autowired private JdbcTemplate jdbcTemplate;

  private User owner;
  private Family family;
  private Category category;

  @BeforeEach
  void setUpFamily() {
    at(LocalDate.of(2026, 12, 1).atTime(9, 0));
    owner = fixtures.getDefaultUser();
    family = fixtures.getDefaultFamily();
    category = fixtures.getDefaultCategory();
  }

  @Test
  @DisplayName("1월 3일에 낼 자동차세는 12월 27일에 활성 구성원마다 이름과 예정일을 적고 금액 없이 한 번 알린다")
  void notifiesEveryActiveMemberSevenDaysBefore() {
    final User member = addMember("member", FamilyMemberStatus.ACTIVE);
    final User left = addMember("left", FamilyMemberStatus.LEFT);
    create(setting("자동차세").dayOfMonth(3).payMonths(List.of(1)));

    runOn(DEC_27.minusDays(1));
    assertThat(allNotices()).isEmpty();

    runOn(DEC_27);
    for (User recipient : List.of(owner, member)) {
      assertThat(noticesFor(recipient))
          .singleElement()
          .satisfies(
              notice -> {
                assertThat(notice.getTitle()).isEqualTo("고정비 납부 예정");
                assertThat(notice.getMessage()).isEqualTo("7일 안에 낼 고정비가 있어요: 자동차세(1월 3일)");
                assertThat(notice.getProcessedDate()).isEqualTo(DEC_27);
                assertThat(notice.getYearMonth()).isEqualTo("2026-12");
                assertThat(notice.getIsRead()).isFalse();
              });
    }
    assertThat(noticesFor(left)).isEmpty();
  }

  @Test
  @DisplayName("같은 날 다시 실행하거나 예정일까지 날마다 실행해도 알림은 늘지 않는다")
  void doesNotRepeatNotice() {
    create(setting("자동차세").dayOfMonth(3).payMonths(List.of(1)).recordMode(CONFIRM));

    runOn(DEC_27);
    runOn(DEC_27);
    scheduler(true, true).runAfterStartup();
    for (int days = 1; days <= 10; days++) {
      runOn(DEC_27.plusDays(days));
    }

    assertThat(messages()).containsExactly("7일 안에 낼 고정비가 있어요: 자동차세(1월 3일)");
  }

  @Test
  @DisplayName("같은 날 보낼 항목은 예정일 순서로 한 알림에 모으고 매달 자동 기록하는 항목은 뺀다")
  void groupsItemsInOneNotice() {
    at(DEC_27.minusDays(1).atTime(9, 0));
    create(setting("자동차보험").dayOfMonth(2).payMonths(List.of(1, 7)));
    create(setting("가스비").lastDay(true).recordMode(CONFIRM));
    create(setting("월세").dayOfMonth(2));
    create(setting("관리비").dayOfMonth(31));
    fixtures.recurringExpenses.recurringExpense(family, category).name("구독료").dayOfMonth(2).build();
    create(setting("재산세").dayOfMonth(2).payMonths(List.of(7)));

    runOn(DEC_27);

    assertThat(messages()).containsExactly("7일 안에 낼 고정비가 있어요: 가스비(12월 31일), 자동차보험(1월 2일)");
  }

  @Test
  @DisplayName("같은 날 알릴 항목이 늘면 메시지만 고치고 읽음 상태는 그대로 둔다")
  void updatesMessageOnSameDay() {
    create(setting("자동차세").dayOfMonth(3).payMonths(List.of(1)));
    runOn(DEC_27);
    notificationService.markAsRead(
        owner.getUuid(),
        family.getUuid(),
        noticesFor(owner).getFirst().getNotificationUuid().getValue());

    create(setting("자동차보험").dayOfMonth(1).payMonths(List.of(1)));
    runOn(DEC_27);

    assertThat(noticesFor(owner))
        .singleElement()
        .satisfies(
            notice -> {
              assertThat(notice.getMessage())
                  .isEqualTo("7일 안에 낼 고정비가 있어요: 자동차보험(1월 1일), 자동차세(1월 3일)");
              assertThat(notice.getIsRead()).isTrue();
            });
  }

  @Test
  @DisplayName("다음 날 알릴 항목은 새 알림에 그 항목만 적고 어제 알림은 그대로 둔다")
  void createsSeparateNoticeOnNextDay() {
    create(setting("자동차세").dayOfMonth(3).payMonths(List.of(1)));
    create(setting("자동차보험").dayOfMonth(4).payMonths(List.of(1)));

    runOn(DEC_27);
    runOn(DEC_27.plusDays(1));

    assertThat(messages())
        .containsExactly("7일 안에 낼 고정비가 있어요: 자동차세(1월 3일)", "7일 안에 낼 고정비가 있어요: 자동차보험(1월 4일)");
  }

  @Test
  @DisplayName("이미 기록한 건은 지출을 지웠어도 알리지 않는다")
  void skipsRecordedItem() {
    final CustomUuid carTax =
        create(setting("자동차세").dayOfMonth(3).payMonths(List.of(1)).recordMode(CONFIRM));
    final CustomUuid insurance =
        create(setting("자동차보험").dayOfMonth(3).payMonths(List.of(1)).recordMode(CONFIRM));
    at(DEC_27.atTime(0, 30));
    confirm(carTax);
    ExpenseResponse deleted = confirm(insurance);
    expenseService.deleteExpense(
        owner.getUuid(), family.getUuid(), CustomUuid.from(deleted.getUuid()));

    runOn(DEC_27);
    runOn(DEC_27.plusDays(1));

    assertThat(allNotices()).isEmpty();
    assertThat(find(carTax).getDueNotifiedMonth()).isNull();
  }

  @Test
  @DisplayName("같은 날 메시지를 고칠 때 그 사이 기록했거나 종료한 건은 뺀다")
  void dropsRecordedAndEndedItemsWhenUpdating() {
    final CustomUuid carTax =
        create(setting("자동차세").dayOfMonth(3).payMonths(List.of(1)).recordMode(CONFIRM));
    final CustomUuid ended = create(setting("헬스장").dayOfMonth(3).payMonths(List.of(1)));
    runOn(DEC_27);
    confirm(carTax);
    service.delete(owner.getUuid(), family.getUuid(), ended);

    create(setting("자동차보험").dayOfMonth(2).payMonths(List.of(1)));
    runOn(DEC_27);

    assertThat(messages()).containsExactly("7일 안에 낼 고정비가 있어요: 자동차보험(1월 2일)");
  }

  @Test
  @DisplayName("종료한 항목은 알리지 않는다")
  void skipsEndedItem() {
    CustomUuid uuid = create(setting("자동차세").dayOfMonth(3).payMonths(List.of(1)));
    service.delete(owner.getUuid(), family.getUuid(), uuid);

    runOn(DEC_27);

    assertThat(allNotices()).isEmpty();
  }

  @Test
  @DisplayName("7일 전 실행을 놓치면 예정일까지는 다음 실행에서 알리고 예정일이 지나면 알리지 않는다")
  void catchesUpUntilDueDate() {
    create(setting("자동차세").dayOfMonth(3).payMonths(List.of(1)).recordMode(CONFIRM));
    runOn(LocalDate.of(2027, 1, 3));
    assertThat(messages()).containsExactly("7일 안에 낼 고정비가 있어요: 자동차세(1월 3일)");

    create(setting("자동차보험").dayOfMonth(5).payMonths(List.of(1)).recordMode(CONFIRM));
    runOn(LocalDate.of(2027, 1, 6));
    assertThat(messages()).hasSize(1);
  }

  @Test
  @DisplayName("예정일까지 3일 남았을 때 등록하면 다음 날 실행에서 알린다")
  void notifiesNextDayWhenRegisteredLate() {
    at(LocalDate.of(2026, 12, 31).atTime(9, 0));
    create(setting("자동차세").dayOfMonth(3).payMonths(List.of(1)));

    runOn(LocalDate.of(2027, 1, 1));

    assertThat(noticesFor(owner))
        .singleElement()
        .satisfies(
            notice -> assertThat(notice.getProcessedDate()).isEqualTo(LocalDate.of(2027, 1, 1)));
  }

  @Test
  @DisplayName("자동 기록하는 연간 항목은 7일 전에 알리고 예정일에 지출을 기록한다")
  void annualAutoSettingIsNotifiedThenRecorded() {
    CustomUuid uuid = create(setting("자동차세").dayOfMonth(3).payMonths(List.of(1)));

    runOn(DEC_27);
    assertThat(expenseCount(uuid)).isZero();
    runOn(LocalDate.of(2027, 1, 3));

    assertThat(expenseCount(uuid)).isEqualTo(1);
    assertThat(messages()).hasSize(1);
  }

  @Test
  @DisplayName("알리지 못한 채 예정일이 된 자동 기록 항목은 먼저 기록하므로 예정 알림을 보내지 않는다")
  void recordsBeforeNotifyingOnDueDate() {
    CustomUuid uuid = create(setting("자동차세").dayOfMonth(3).payMonths(List.of(1)));

    runOn(LocalDate.of(2027, 1, 3));

    assertThat(expenseCount(uuid)).isEqualTo(1);
    assertThat(allNotices()).isEmpty();
  }

  @Test
  @DisplayName("매달 확인하는 항목은 다음 달 건도 7일 전에 다시 알린다")
  void notifiesEachMonth() {
    create(setting("가스비").dayOfMonth(20).recordMode(CONFIRM));

    runOn(LocalDate.of(2026, 12, 13));
    runOn(LocalDate.of(2027, 1, 12));
    runOn(LocalDate.of(2027, 1, 13));

    assertThat(messages())
        .containsExactly("7일 안에 낼 고정비가 있어요: 가스비(12월 20일)", "7일 안에 낼 고정비가 있어요: 가스비(1월 20일)");
  }

  @Test
  @DisplayName("이름과 금액만 고치면 다시 알리지 않고 납부일을 고치면 새 예정일로 알린다")
  void notifiesAgainOnlyWhenScheduleChanges() {
    CustomUuid uuid = create(setting("자동차세").dayOfMonth(3).payMonths(List.of(1)));
    runOn(DEC_27);

    update(uuid, RecurringExpenseDto.Update.builder().name("자동차세 연납").amount(BigDecimal.TEN));
    runOn(DEC_27.plusDays(1));
    assertThat(messages()).hasSize(1);

    update(uuid, RecurringExpenseDto.Update.builder().dayOfMonth(10));
    runOn(LocalDate.of(2027, 1, 2));
    assertThat(messages()).hasSize(1);
    runOn(LocalDate.of(2027, 1, 3));
    assertThat(messages()).last().isEqualTo("7일 안에 낼 고정비가 있어요: 자동차세 연납(1월 10일)");
  }

  @Test
  @DisplayName("서버 시간대가 달라도 한국 시간 자정이 지나야 7일 전으로 본다")
  void usesKoreanMidnight() {
    create(setting("자동차세").dayOfMonth(3).payMonths(List.of(1)));

    at(DEC_27.minusDays(1).atTime(23, 59));
    scheduler(true, true).runDaily();
    assertThat(allNotices()).isEmpty();

    at(DEC_27.atTime(0, 0));
    scheduler(true, true).runDaily();
    assertThat(noticesFor(owner))
        .singleElement()
        .satisfies(notice -> assertThat(notice.getProcessedDate()).isEqualTo(DEC_27));
  }

  @Test
  @DisplayName("한 가족의 알림 저장이 실패하면 표시도 취소해 다음 실행에서 보내고 다른 가족은 그대로 알린다")
  void rollsBackMarkWhenSavingFails() {
    User otherOwner = fixtures.users.user().email("other-owner@example.com").build();
    Family otherFamily = fixtures.families.family().name("다른 가족").owner(otherOwner).build();
    Category otherCategory = fixtures.categories.category(otherFamily).name("세금").build();
    final CustomUuid failed = create(setting("자동차세").dayOfMonth(3).payMonths(List.of(1)));
    service.create(
        otherOwner.getUuid(),
        otherFamily.getUuid(),
        setting("다른 집 보험")
            .categoryUuid(otherCategory.getUuid().getValue())
            .dayOfMonth(3)
            .payMonths(List.of(1))
            .build());

    jdbcTemplate.execute(
        "ALTER TABLE notifications ADD CONSTRAINT reject_due_notice CHECK (family_uuid <> '"
            + family.getUuid().getValue()
            + "')");
    try {
      runOn(DEC_27);
      assertThat(noticesFor(owner)).isEmpty();
      assertThat(find(failed).getDueNotifiedMonth()).isNull();
      assertThat(find(failed).getDueNotifiedOn()).isNull();
      assertThat(
              notificationRepository.findByFamilyAndUser(
                  otherFamily.getUuid(), otherOwner.getUuid()))
          .extracting(Notification::getMessage)
          .containsExactly("7일 안에 낼 고정비가 있어요: 다른 집 보험(1월 3일)");
    } finally {
      jdbcTemplate.execute("ALTER TABLE notifications DROP CONSTRAINT reject_due_notice");
    }

    runOn(DEC_27.plusDays(1));
    assertThat(messages()).containsExactly("7일 안에 낼 고정비가 있어요: 자동차세(1월 3일)");
  }

  @Test
  @DisplayName("예정 알림 스위치와 자동 기록 스위치는 서로 영향을 주지 않는다")
  void switchesAreIndependent() {
    final CustomUuid monthly = create(setting("월세").dayOfMonth(27));
    create(setting("자동차세").dayOfMonth(3).payMonths(List.of(1)));
    at(DEC_27.atTime(1, 0));

    scheduler(false, false).runDaily();
    scheduler(false, false).runAfterStartup();
    assertThat(expenseCount(monthly)).isZero();
    assertThat(allNotices()).isEmpty();

    scheduler(true, false).runDaily();
    scheduler(true, false).runAfterStartup();
    assertThat(expenseCount(monthly)).isEqualTo(1);
    assertThat(allNotices()).isEmpty();

    scheduler(false, true).runAfterStartup();
    assertThat(allNotices()).hasSize(1);
  }

  @Test
  @DisplayName("알림을 보내거나 저장에 실패해도 로그에 항목 이름과 금액을 남기지 않는다")
  void keepsNameAndAmountOutOfLogs() {
    create(setting("비밀항목").dayOfMonth(3).payMonths(List.of(1)));
    // p6spy 는 테스트와 로컬에서만 SQL 을 남기므로 애플리케이션 로그만 본다
    Logger logger = (Logger) LoggerFactory.getLogger("com.bifos.accountbook");
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);
    try {
      jdbcTemplate.execute(
          "ALTER TABLE notifications ADD CONSTRAINT reject_notice CHECK (type <> 'RECURRING_EXPENSE_DUE')");
      try {
        runOn(DEC_27);
      } finally {
        jdbcTemplate.execute("ALTER TABLE notifications DROP CONSTRAINT reject_notice");
      }
      runOn(DEC_27);
    } finally {
      logger.detachAppender(appender);
    }

    assertThat(messages()).hasSize(1);
    assertThat(appender.list)
        .extracting(ILoggingEvent::getFormattedMessage)
        .anyMatch(line -> line.startsWith("Failed to record recurring expense due notice"))
        .anyMatch(line -> line.startsWith("Recurring expense due notice recorded"))
        .noneMatch(line -> line.contains("비밀항목") || line.contains(AMOUNT.toPlainString()));
    assertThat(appender.list).extracting(ILoggingEvent::getThrowableProxy).containsOnlyNulls();
  }

  private RecurringExpenseScheduler scheduler(boolean enabled, boolean dueNoticeEnabled) {
    return new RecurringExpenseScheduler(
        repository, generator, dueNotifier, eventPublisher, enabled, dueNoticeEnabled);
  }

  private void runOn(LocalDate date) {
    at(date.atTime(1, 0));
    scheduler(true, true).runDaily();
  }

  private void at(LocalDateTime koreanTime) {
    clock.setTo(
        LocalDateTime.ofInstant(koreanTime.atZone(BusinessTime.ZONE).toInstant(), ZoneOffset.UTC));
  }

  private RecurringExpenseDto.Create.CreateBuilder setting(String name) {
    return RecurringExpenseDto.Create.builder()
        .categoryUuid(category.getUuid().getValue())
        .name(name)
        .amount(AMOUNT);
  }

  private CustomUuid create(RecurringExpenseDto.Create.CreateBuilder setting) {
    return CustomUuid.from(
        service.create(owner.getUuid(), family.getUuid(), setting.build()).getUuid());
  }

  private void update(CustomUuid uuid, RecurringExpenseDto.Update.UpdateBuilder change) {
    service.update(owner.getUuid(), family.getUuid(), uuid, change.build());
  }

  private ExpenseResponse confirm(CustomUuid uuid) {
    return service.confirm(
        owner.getUuid(),
        family.getUuid(),
        uuid,
        new RecurringExpenseDto.Confirm(JANUARY, AMOUNT, null));
  }

  private RecurringExpense find(CustomUuid uuid) {
    return repository.findActiveByUuid(uuid).orElseThrow();
  }

  private User addMember(String name, FamilyMemberStatus status) {
    User user = fixtures.users.user().email(name + "@example.com").build();
    familyMemberRepository.save(
        FamilyMember.builder()
            .familyUuid(family.getUuid())
            .userUuid(user.getUuid())
            .status(status)
            .build());
    return user;
  }

  private List<Notification> allNotices() {
    return notificationRepository.findByFamilyAndType(
        family.getUuid(), NotificationType.RECURRING_EXPENSE_DUE);
  }

  /** 보낸 순서다. */
  private List<Notification> noticesFor(User recipient) {
    return allNotices().stream()
        .filter(notice -> recipient.getUuid().equals(notice.getUserUuid()))
        .sorted(Comparator.comparing(Notification::getProcessedDate))
        .toList();
  }

  private List<String> messages() {
    return noticesFor(owner).stream().map(Notification::getMessage).toList();
  }

  private int expenseCount(CustomUuid uuid) {
    return jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM expenses WHERE recurring_expense_uuid = ?",
        Integer.class,
        uuid.getValue());
  }

  @TestConfiguration
  static class UtcClockConfig {

    @Bean
    @Primary
    MutableClock utcMutableClock() {
      return new MutableClock(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC);
    }
  }
}
