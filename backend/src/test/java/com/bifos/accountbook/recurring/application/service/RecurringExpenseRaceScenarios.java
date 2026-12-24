package com.bifos.accountbook.recurring.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.family.application.dto.CreateFamilyRequest;
import com.bifos.accountbook.family.application.service.FamilyService;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.recurring.application.dto.RecurringExpenseDto;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode;
import com.bifos.accountbook.shared.MutableClock;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import com.bifos.accountbook.user.domain.repository.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 확인, 자동 기록, 예정 알림, 설정 변경이 겹칠 때 가족 잠금을 얻은 뒤의 값으로 판단하는지 본다. H2 와 MySQL 테스트가 같은 시나리오를 물려받는다.
 *
 * <p>MySQL 의 REPEATABLE READ 에서는 잠금을 기다리기 전에 읽은 스냅샷이 남으므로 H2 만으로는 확인되지 않는다.
 */
@Import(MutableClock.Config.class)
abstract class RecurringExpenseRaceScenarios {

  /** 겹친 쓰기가 잠금에 닿을 때까지 커밋을 미루는 시간. H2 의 기본 잠금 제한(1초)보다 짧다. */
  private static final long OVERLAP_MILLIS = 250;

  private static final BigDecimal AMOUNT = new BigDecimal("150000");
  private static final YearMonth MAY = YearMonth.of(2026, 5);
  private static final LocalDate DUE_DATE = LocalDate.of(2026, 5, 15);

  @Autowired private MutableClock clock;
  @Autowired private UserRepository userRepository;
  @Autowired private FamilyService familyService;
  @Autowired protected FamilyRepository familyRepository;
  @Autowired private CategoryRepository categoryRepository;
  @Autowired private RecurringExpenseService service;
  @Autowired private RecurringExpenseGenerator generator;
  @Autowired private RecurringExpenseDueNotifier dueNotifier;
  @Autowired protected TransactionTemplate transactionTemplate;
  @Autowired protected JdbcTemplate jdbcTemplate;

  protected CustomUuid familyUuid;
  protected CustomUuid ownerUuid;
  private String categoryUuid;

  @BeforeEach
  void setUpFamily() {
    clock.setTo(LocalDate.of(2026, 5, 1).atTime(9, 0));
    String unique = UUID.randomUUID().toString();
    ownerUuid =
        userRepository
            .save(
                User.builder()
                    .name("경합")
                    .email(unique + "@example.com")
                    .provider("google")
                    .providerId(unique)
                    .build())
            .getUuid();
    familyUuid =
        CustomUuid.from(
            familyService
                .createFamily(ownerUuid, CreateFamilyRequest.builder().name("경합 가족").build())
                .getUuid());
    categoryUuid =
        categoryRepository
            .save(Category.builder().familyUuid(familyUuid).name("경합-" + unique).build())
            .getUuid()
            .getValue();
  }

  @Test
  @DisplayName("같은 달을 동시에 확인하면 하나만 기록하고 나머지는 RECURRING_EXPENSE_ALREADY_RECORDED 로 거절한다")
  void confirmsOnceWhenConcurrent() throws Exception {
    CustomUuid uuid = register(RecurringExpenseRecordMode.CONFIRM);
    clock.setTo(DUE_DATE.atTime(9, 0));

    List<Throwable> results = whileFamilyLocked(() -> {}, () -> confirm(uuid), () -> confirm(uuid));

    assertThat(results).filteredOn(Objects::isNull).hasSize(1);
    assertThat(results).filteredOn(Objects::nonNull).hasSize(1).allSatisfy(this::assertRecorded);
    assertThat(expenseCount(uuid)).isEqualTo(1);
  }

  @Test
  @DisplayName("확인이 잠금을 기다리는 동안 설정이 종료되면 RECURRING_EXPENSE_NOT_FOUND 로 거절하고 기록하지 않는다")
  void confirmSeesEndCommittedWhileWaiting() throws Exception {
    CustomUuid uuid = register(RecurringExpenseRecordMode.CONFIRM);
    clock.setTo(DUE_DATE.atTime(9, 0));

    List<Throwable> results =
        whileFamilyLocked(() -> service.delete(ownerUuid, familyUuid, uuid), () -> confirm(uuid));

    assertThat(results)
        .singleElement()
        .satisfies(error -> assertCode(error, ErrorCode.RECURRING_EXPENSE_NOT_FOUND));
    assertThat(expenseCount(uuid)).isZero();
  }

  @Test
  @DisplayName("자동 기록이 잠금을 기다리는 동안 납부일이 바뀌면 옛 납부일로 기록하지 않는다")
  void generatorSeesScheduleChangeCommittedWhileWaiting() throws Exception {
    CustomUuid uuid = register(RecurringExpenseRecordMode.AUTO);
    clock.setTo(DUE_DATE.atTime(1, 0));

    List<Throwable> results =
        whileFamilyLocked(
            () -> update(uuid, RecurringExpenseDto.Update.builder().dayOfMonth(14)),
            () -> assertThat(generator.generate(familyUuid, uuid)).isFalse());

    assertThat(results).containsOnlyNulls();
    assertThat(expenseCount(uuid)).isZero();
  }

  @Test
  @DisplayName("자동 기록이 잠금을 기다리는 동안 금액이 바뀌면 새 금액으로 기록한다")
  void generatorSeesAmountChangeCommittedWhileWaiting() throws Exception {
    CustomUuid uuid = register(RecurringExpenseRecordMode.AUTO);
    clock.setTo(DUE_DATE.atTime(1, 0));

    List<Throwable> results =
        whileFamilyLocked(
            () -> update(uuid, RecurringExpenseDto.Update.builder().amount(BigDecimal.TEN)),
            () -> assertThat(generator.generate(familyUuid, uuid)).isTrue());

    assertThat(results).containsOnlyNulls();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT amount FROM expenses WHERE recurring_expense_uuid = ?",
                BigDecimal.class,
                uuid.getValue()))
        .isEqualByComparingTo(BigDecimal.TEN);
  }

  @Test
  @DisplayName("자동 기록을 동시에 실행해도 한 달에 하나만 기록한다")
  void generatesOnceWhenConcurrent() throws Exception {
    CustomUuid uuid = register(RecurringExpenseRecordMode.AUTO);
    clock.setTo(DUE_DATE.atTime(1, 0));

    List<Throwable> results =
        whileFamilyLocked(
            () -> {},
            () -> generator.generate(familyUuid, uuid),
            () -> generator.generate(familyUuid, uuid));

    assertThat(results).containsOnlyNulls();
    assertThat(expenseCount(uuid)).isEqualTo(1);
  }

  @Test
  @DisplayName("예정 알림을 동시에 실행해도 구성원마다 한 행만 만든다")
  void notifiesOnceWhenConcurrent() throws Exception {
    register(RecurringExpenseRecordMode.CONFIRM);
    clock.setTo(DUE_DATE.minusDays(7).atTime(1, 0));

    List<Throwable> results =
        whileFamilyLocked(
            () -> {},
            () -> dueNotifier.notifyFamily(familyUuid),
            () -> dueNotifier.notifyFamily(familyUuid));

    assertThat(results).containsOnlyNulls();
    assertThat(dueNoticeCount()).isEqualTo(1);
  }

  @Test
  @DisplayName("예정 알림이 잠금을 기다리는 동안 확인해서 기록하면 알리지 않는다")
  void noticeSeesConfirmCommittedWhileWaiting() throws Exception {
    CustomUuid uuid = register(RecurringExpenseRecordMode.CONFIRM);
    clock.setTo(DUE_DATE.minusDays(7).atTime(1, 0));

    List<Throwable> results =
        whileFamilyLocked(
            () -> confirm(uuid), () -> assertThat(dueNotifier.notifyFamily(familyUuid)).isFalse());

    assertThat(results).containsOnlyNulls();
    assertThat(dueNoticeCount()).isZero();
  }

  @Test
  @DisplayName("예정 알림이 잠금을 기다리는 동안 설정이 종료되면 알리지 않는다")
  void noticeSeesEndCommittedWhileWaiting() throws Exception {
    CustomUuid uuid = register(RecurringExpenseRecordMode.CONFIRM);
    clock.setTo(DUE_DATE.minusDays(7).atTime(1, 0));

    List<Throwable> results =
        whileFamilyLocked(
            () -> service.delete(ownerUuid, familyUuid, uuid),
            () -> assertThat(dueNotifier.notifyFamily(familyUuid)).isFalse());

    assertThat(results).containsOnlyNulls();
    assertThat(dueNoticeCount()).isZero();
  }

  /** 가족을 잠근 채 다른 스레드에서 쓰기를 시작하고, 잠금을 쥔 쪽의 변경을 커밋한다. 쓰기마다 던진 예외를 돌려주고 성공했으면 null 이다. */
  private List<Throwable> whileFamilyLocked(Runnable change, ThrowingCallable... writes)
      throws Exception {
    try (var executor = Executors.newFixedThreadPool(writes.length)) {
      List<Future<Throwable>> pending = new ArrayList<>();
      transactionTemplate.executeWithoutResult(
          tx -> {
            familyRepository.lockActiveByUuid(familyUuid).orElseThrow();
            for (ThrowingCallable write : writes) {
              pending.add(executor.submit(() -> catchThrowable(write)));
            }
            waitForOverlap(pending.getFirst());
            change.run();
          });
      List<Throwable> results = new ArrayList<>();
      for (Future<Throwable> future : pending) {
        results.add(future.get(10, TimeUnit.SECONDS));
      }
      return results;
    }
  }

  private static void waitForOverlap(Future<Throwable> future) {
    try {
      future.get(OVERLAP_MILLIS, TimeUnit.MILLISECONDS);
      throw new IllegalStateException("겹친 쓰기가 가족 잠금을 기다리지 않았다");
    } catch (TimeoutException e) {
      // 쓰기가 가족 잠금을 기다린다
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    } catch (ExecutionException e) {
      throw new IllegalStateException(e);
    }
  }

  protected CustomUuid register(RecurringExpenseRecordMode mode) {
    return CustomUuid.from(
        service
            .create(
                ownerUuid,
                familyUuid,
                RecurringExpenseDto.Create.builder()
                    .categoryUuid(categoryUuid)
                    .name("자동차세")
                    .amount(AMOUNT)
                    .dayOfMonth(DUE_DATE.getDayOfMonth())
                    .recordMode(mode)
                    .build())
            .getUuid());
  }

  private void confirm(CustomUuid uuid) {
    service.confirm(
        ownerUuid, familyUuid, uuid, new RecurringExpenseDto.Confirm(MAY, AMOUNT, null));
  }

  private void update(CustomUuid uuid, RecurringExpenseDto.Update.UpdateBuilder change) {
    service.update(ownerUuid, familyUuid, uuid, change.build());
  }

  protected void assertRecorded(Throwable error) {
    assertCode(error, ErrorCode.RECURRING_EXPENSE_ALREADY_RECORDED);
  }

  private static void assertCode(Throwable error, ErrorCode code) {
    assertThat(error)
        .isInstanceOfSatisfying(
            BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
  }

  private int dueNoticeCount() {
    return jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM notifications WHERE family_uuid = ? AND type = ?",
        Integer.class,
        familyUuid.getValue(),
        "RECURRING_EXPENSE_DUE");
  }

  protected int expenseCount(CustomUuid uuid) {
    return jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM expenses WHERE recurring_expense_uuid = ?",
        Integer.class,
        uuid.getValue());
  }
}
