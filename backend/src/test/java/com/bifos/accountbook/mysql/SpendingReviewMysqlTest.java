package com.bifos.accountbook.mysql;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.dashboard.application.dto.BudgetTotalAsOfResponse;
import com.bifos.accountbook.dashboard.application.service.DashboardService;
import com.bifos.accountbook.expense.application.dto.CreateExpenseRequest;
import com.bifos.accountbook.expense.application.dto.ExpenseResponse;
import com.bifos.accountbook.expense.application.dto.UpdateExpenseRequest;
import com.bifos.accountbook.expense.application.service.ExpenseService;
import com.bifos.accountbook.expense.domain.repository.ExpenseHistoryGuaranteeRepository;
import com.bifos.accountbook.family.application.dto.CreateFamilyRequest;
import com.bifos.accountbook.family.application.service.FamilyService;
import com.bifos.accountbook.monthlygoal.application.dto.ReplaceMonthlyGoalRequest;
import com.bifos.accountbook.monthlygoal.application.service.MonthlyGoalService;
import com.bifos.accountbook.shared.MutableClock;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import com.bifos.accountbook.user.domain.repository.UserRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Flyway 를 적용한 실제 MySQL 에서 조회와 쓰기의 경합, 같은 버전 목표 저장의 경합을 본다 (ADR-B30, ADR-B31).
 *
 * <p>backend/scripts/check-migrations-mysql.sh 가 컨테이너를 띄우고 ./gradlew mysqlTest 로 실행한다. 정리 단계가 H2 전용
 * SQL 을 쓰는 @FosSpringBootTest 대신 테스트마다 새 사용자와 가족을 만들고 끝나면 그 가족의 행을 지운다.
 */
@Tag("mysql")
@EnabledIfSystemProperty(named = "accountbook.mysql.url", matches = ".+")
@SpringBootTest
@Import(MutableClock.Config.class)
@DisplayName("월말 지출 리뷰 MySQL 경합")
class SpendingReviewMysqlTest {

  private static final LocalDateTime T0 = LocalDateTime.of(2026, 11, 10, 10, 0);
  private static final YearMonth NOVEMBER = YearMonth.of(2026, 11);
  private static final long BLOCKED_MILLIS = 700;

  @DynamicPropertySource
  static void mysql(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", () -> System.getProperty("accountbook.mysql.url"));
    registry.add(
        "spring.datasource.username", () -> System.getProperty("accountbook.mysql.username"));
    registry.add(
        "spring.datasource.password", () -> System.getProperty("accountbook.mysql.password"));
    registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
    registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    // 테스트의 application.yml 이 main 의 것을 가려, 운영 이름 규칙(이름 그대로)을 다시 준다
    registry.add(
        "spring.jpa.hibernate.naming.physical-strategy",
        () -> "org.hibernate.boot.model.naming.PhysicalNamingStrategyStandardImpl");
    registry.add("spring.flyway.enabled", () -> "false");
  }

  @Autowired private MutableClock clock;
  @Autowired private UserRepository userRepository;
  @Autowired private FamilyService familyService;
  @Autowired private CategoryRepository categoryRepository;
  @Autowired private ExpenseService expenseService;
  @Autowired private DashboardService dashboardService;
  @Autowired private MonthlyGoalService monthlyGoalService;
  @Autowired private ExpenseHistoryGuaranteeRepository guaranteeRepository;
  @Autowired private PlatformTransactionManager transactionManager;
  @Autowired private EntityManager entityManager;
  @Autowired private JdbcTemplate jdbcTemplate;

  private final ExecutorService executor = Executors.newFixedThreadPool(2);
  private CustomUuid userUuid;
  private CustomUuid familyUuid;
  private Category food;

  @BeforeEach
  void setUp() {
    clock.setTo(T0);
    if (guaranteeRepository.findStartedAt().isEmpty()) {
      guaranteeRepository.start(LocalDateTime.of(2026, 1, 1, 0, 0));
    }
    String unique = UUID.randomUUID().toString();
    User user =
        userRepository.save(
            User.builder()
                .name("경합")
                .email(unique + "@example.com")
                .provider("google")
                .providerId(unique)
                .build());
    userUuid = user.getUuid();
    familyUuid =
        CustomUuid.from(
            familyService
                .createFamily(
                    userUuid,
                    CreateFamilyRequest.builder()
                        .name("경합 가족")
                        .monthlyBudget(BigDecimal.ZERO)
                        .build())
                .getUuid());
    food =
        categoryRepository.save(
            Category.builder().familyUuid(familyUuid).name("외식-" + unique.substring(0, 8)).build());
  }

  @AfterEach
  void tearDown() {
    executor.shutdownNow();
    String family = familyUuid.getValue();
    jdbcTemplate.update("DELETE FROM expense_revisions WHERE family_uuid = ?", family);
    jdbcTemplate.update("DELETE FROM expenses WHERE family_uuid = ?", family);
    jdbcTemplate.update(
        "DELETE i FROM monthly_goal_items i JOIN monthly_goals g ON g.uuid = i.monthly_goal_uuid"
            + " WHERE g.family_uuid = ?",
        family);
    jdbcTemplate.update("DELETE FROM monthly_goals WHERE family_uuid = ?", family);
  }

  /** 기준 시각 뒤에 끼어드는 변경. 앞뒤 합계를 함께 정한다. */
  enum Change {
    UPDATE("200"),
    REFUND("40"),
    CREATE("200"),
    DELETE("0");

    final String after;

    Change(String after) {
      this.after = after;
    }
  }

  @ParameterizedTest(name = "{0}: 먼저 시작한 쓰기가 커밋하면 바뀐 값, 롤백하면 원래 값을 기다렸다 읽는다")
  @EnumSource(Change.class)
  @DisplayName("쓰기가 커밋 직전에 멈추면 조회가 기다린다")
  void readWaitsForInFlightWrite(Change change) throws Exception {
    for (boolean commit : List.of(true, false)) {
      String base = baseline();
      clock.setTo(T0.plusMinutes(1));

      CountDownLatch written = new CountDownLatch(1);
      CountDownLatch release = new CountDownLatch(1);
      final Future<?> writer =
          executor.submit(
              () ->
                  inTransaction(
                      () -> {
                        apply(change, base);
                        entityManager.flush();
                        written.countDown();
                        await(release);
                        return commit;
                      }));
      assertThat(written.await(10, TimeUnit.SECONDS)).isTrue();

      clock.setTo(T0.plusMinutes(2));
      Future<BudgetTotalAsOfResponse> reader = executor.submit(() -> totalAt(null));
      assertBlocked(reader);
      release.countDown();
      writer.get(10, TimeUnit.SECONDS);

      BudgetTotalAsOfResponse read = reader.get(10, TimeUnit.SECONDS);
      assertThat(read.isTracked()).isTrue();
      assertThat(read.getTotal())
          .as("%s %s", change, commit ? "커밋" : "롤백")
          .isEqualByComparingTo(commit ? change.after : "100");
      cleanExpenses();
    }
  }

  @ParameterizedTest(name = "{0}: 조회가 먼저 잠그면 같은 시계 눈금의 변경도 기준 시각 뒤로 간다")
  @EnumSource(Change.class)
  @DisplayName("조회가 먼저 잠그면 쓰기가 기다리고 같은 기준 시각의 합계는 그대로다")
  void writeAfterReadDoesNotChangeReadTotal(Change change) throws Exception {
    String base = baseline();
    clock.setTo(T0.plusMinutes(1));

    CountDownLatch read = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    final Future<BudgetTotalAsOfResponse> reader =
        executor.submit(
            () ->
                inTransaction(
                    () -> {
                      BudgetTotalAsOfResponse response = totalAt(null);
                      read.countDown();
                      await(release);
                      return response;
                    }));
    assertThat(read.await(10, TimeUnit.SECONDS)).isTrue();

    Future<?> writer = executor.submit(() -> apply(change, base));
    assertBlocked(writer);
    release.countDown();
    final BudgetTotalAsOfResponse first = reader.get(10, TimeUnit.SECONDS);
    writer.get(10, TimeUnit.SECONDS);

    assertThat(first.getTotal()).isEqualByComparingTo("100");
    BudgetTotalAsOfResponse again = totalAt(first.getAt());
    assertThat(again.isTracked()).isTrue();
    assertThat(again.getTotal()).isEqualByComparingTo("100");
    BudgetTotalAsOfResponse next = totalAt(null);
    assertThat(next.getAt()).isAfter(first.getAt());
    assertThat(next.getTotal()).isEqualByComparingTo(change.after);

    LocalDateTime cutoff =
        jdbcTemplate.queryForObject(
            "SELECT expense_history_cutoff FROM families WHERE uuid = ?",
            LocalDateTime.class,
            familyUuid.getValue());
    assertThat(cutoff).isEqualTo(next.getAt().toLocalDateTime());
  }

  @ParameterizedTest(name = "expectedVersion {0} 인 저장 둘이 겹치면 하나만 성공한다")
  @ValueSource(ints = {0, 1})
  @DisplayName("같은 버전 목표 저장 둘이 겹치면 하나만 성공하고 다른 하나는 MG001 이다")
  void concurrentGoalSaves(int version) throws Exception {
    if (version == 1) {
      monthlyGoalService.replaceMonthlyGoal(userUuid, familyUuid, NOVEMBER, goal(0, 100000));
    }
    CountDownLatch saved = new CountDownLatch(1);
    CountDownLatch release = new CountDownLatch(1);
    final Future<?> first =
        executor.submit(
            () ->
                inTransaction(
                    () -> {
                      monthlyGoalService.replaceMonthlyGoal(
                          userUuid, familyUuid, NOVEMBER, goal(version, 1000));
                      saved.countDown();
                      await(release);
                      return true;
                    }));
    assertThat(saved.await(10, TimeUnit.SECONDS)).isTrue();

    Future<?> second =
        executor.submit(
            () ->
                monthlyGoalService.replaceMonthlyGoal(
                    userUuid, familyUuid, NOVEMBER, goal(version, 2000)));
    assertBlocked(second);
    release.countDown();
    first.get(10, TimeUnit.SECONDS);

    assertThatThrownBy(() -> second.get(10, TimeUnit.SECONDS))
        .isInstanceOf(ExecutionException.class)
        .cause()
        .isInstanceOf(BusinessException.class)
        .extracting(e -> ((BusinessException) e).getErrorCode())
        .isEqualTo(ErrorCode.MONTHLY_GOAL_VERSION_CONFLICT);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM monthly_goals WHERE family_uuid = ?",
                Integer.class,
                familyUuid.getValue()))
        .isEqualTo(1);
    assertThat(
            monthlyGoalService
                .getMonthlyGoal(userUuid, familyUuid, NOVEMBER)
                .getItems()
                .get(0)
                .getAmount())
        .isEqualByComparingTo("1000");
  }

  @Test
  @DisplayName("환급 전, 환급 뒤, 환급 뒤 삭제한 시각의 합계가 그때의 실부담액이고 환급 날짜가 그대로 읽힌다")
  void refundIsReflectedAsOf() {
    String expense = baseline();
    LocalDate refundedOn = LocalDate.of(2026, 11, 9);
    clock.setTo(T0.plusMinutes(1));
    expenseService.updateExpense(
        userUuid,
        familyUuid,
        CustomUuid.from(expense),
        UpdateExpenseRequest.builder()
            .refundAmount(new BigDecimal("60"))
            .refundedOn(refundedOn)
            .build());

    ExpenseResponse stored =
        expenseService.getExpense(userUuid, familyUuid, CustomUuid.from(expense));
    assertThat(stored.getAmount()).isEqualByComparingTo("100");
    assertThat(stored.getRefundAmount()).isEqualByComparingTo("60");
    assertThat(stored.getNetAmount()).isEqualByComparingTo("40");
    assertThat(stored.getRefundedOn()).isEqualTo(refundedOn);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT CAST(refunded_on AS CHAR) FROM expenses WHERE uuid = ?",
                String.class,
                expense))
        .isEqualTo("2026-11-09");
    assertThat(dashboardService.getMonthlyStats(userUuid, familyUuid, 2026, 11).getMonthlyExpense())
        .isEqualByComparingTo("40");
    assertThat(
            dashboardService
                .getCategoryBreakdown(userUuid, familyUuid, 2026, 11, false)
                .getTotalExpense())
        .isEqualByComparingTo("40");
    assertThat(dashboardService.getDailyStats(userUuid, familyUuid, 2026, 11).getTotalExpense())
        .isEqualByComparingTo("40");

    clock.setTo(T0.plusMinutes(2));
    expenseService.deleteExpense(userUuid, familyUuid, CustomUuid.from(expense));
    clock.setTo(T0.plusMinutes(3));

    assertThat(totalAt(offset(T0.plusSeconds(30))).getTotal()).isEqualByComparingTo("100");
    assertThat(totalAt(offset(T0.plusSeconds(90))).getTotal()).isEqualByComparingTo("40");
    assertThat(totalAt(offset(T0.plusSeconds(150))).getTotal()).isEqualByComparingTo("0");
  }

  private static OffsetDateTime offset(LocalDateTime local) {
    return local.atZone(MutableClock.ZONE).toOffsetDateTime();
  }

  /** 100원 지출 하나를 만들고 그 UUID 를 돌려준다. */
  private String baseline() {
    clock.setTo(T0);
    return create("100");
  }

  private void apply(Change change, String base) {
    switch (change) {
      case UPDATE ->
          expenseService.updateExpense(
              userUuid,
              familyUuid,
              CustomUuid.from(base),
              new UpdateExpenseRequest(
                  null, new BigDecimal("200"), null, null, null, null, null, null, null));
      case REFUND ->
          expenseService.updateExpense(
              userUuid,
              familyUuid,
              CustomUuid.from(base),
              UpdateExpenseRequest.builder().refundAmount(new BigDecimal("60")).build());
      case CREATE -> create("100");
      case DELETE -> expenseService.deleteExpense(userUuid, familyUuid, CustomUuid.from(base));
      default -> throw new IllegalStateException();
    }
  }

  private String create(String amount) {
    return expenseService
        .createExpense(
            userUuid,
            familyUuid,
            new CreateExpenseRequest(
                food.getUuid().getValue(),
                new BigDecimal(amount),
                "경합",
                LocalDateTime.of(2026, 11, 5, 12, 0),
                null,
                null,
                null,
                null))
        .getUuid();
  }

  private BudgetTotalAsOfResponse totalAt(OffsetDateTime at) {
    return dashboardService.getBudgetTotalAsOf(userUuid, familyUuid, NOVEMBER, at);
  }

  private void cleanExpenses() {
    jdbcTemplate.update(
        "DELETE FROM expense_revisions WHERE family_uuid = ?", familyUuid.getValue());
    jdbcTemplate.update("DELETE FROM expenses WHERE family_uuid = ?", familyUuid.getValue());
  }

  private ReplaceMonthlyGoalRequest goal(int expectedVersion, long amount) {
    return new ReplaceMonthlyGoalRequest(
        expectedVersion,
        List.of(
            new ReplaceMonthlyGoalRequest.Item(
                food.getUuid().getValue(), BigDecimal.valueOf(amount), "근거")));
  }

  /** READ COMMITTED 트랜잭션에서 실행하고, 콜백이 false 를 돌려주면 롤백한다. */
  private <T> T inTransaction(Supplier<T> body) {
    TransactionTemplate template = new TransactionTemplate(transactionManager);
    template.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    return template.execute(
        status -> {
          T result = body.get();
          if (Boolean.FALSE.equals(result)) {
            status.setRollbackOnly();
          }
          return result;
        });
  }

  private static void await(CountDownLatch latch) {
    try {
      if (!latch.await(30, TimeUnit.SECONDS)) {
        throw new IllegalStateException("기다림이 끝나지 않았다");
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    }
  }

  private static void assertBlocked(Future<?> future) throws Exception {
    assertThatThrownBy(() -> future.get(BLOCKED_MILLIS, TimeUnit.MILLISECONDS))
        .isInstanceOf(TimeoutException.class);
  }
}
