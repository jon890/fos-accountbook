package com.bifos.accountbook.expense.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.expense.application.dto.CreateExpenseRequest;
import com.bifos.accountbook.expense.application.dto.ExpenseResponse;
import com.bifos.accountbook.expense.application.dto.UpdateExpenseRequest;
import com.bifos.accountbook.expense.domain.entity.Expense;
import com.bifos.accountbook.expense.domain.entity.ExpenseRevision;
import com.bifos.accountbook.expense.domain.repository.ExpenseRepository;
import com.bifos.accountbook.expense.domain.repository.ExpenseRevisionRepository;
import com.bifos.accountbook.family.application.dto.CreateFamilyRequest;
import com.bifos.accountbook.family.application.service.FamilyService;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.recurring.application.service.RecurringExpenseGenerator;
import com.bifos.accountbook.recurring.domain.entity.RecurringExpense;
import com.bifos.accountbook.recurring.domain.repository.RecurringExpenseRepository;
import com.bifos.accountbook.shared.MutableClock;
import com.bifos.accountbook.shared.TestFixturesSupport;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

/** 지출에 환급액과 환급받은 날짜를 적는 규칙을 본다. */
@DisplayName("지출 환급")
@Import(MutableClock.Config.class)
class ExpenseRefundTest extends TestFixturesSupport {

  private static final LocalDate TODAY = LocalDate.of(2026, 12, 5);
  private static final LocalDateTime PAID_AT = LocalDateTime.of(2026, 11, 10, 14, 30);

  @Autowired private MutableClock clock;
  @Autowired private ExpenseService expenseService;
  @Autowired private FamilyService familyService;
  @Autowired private FamilyRepository familyRepository;
  @Autowired private ExpenseRepository expenseRepository;
  @Autowired private ExpenseRevisionRepository revisionRepository;
  @Autowired private RecurringExpenseGenerator recurringExpenseGenerator;
  @Autowired private RecurringExpenseRepository recurringExpenseRepository;

  private User user;
  private Family family;
  private Category hospital;

  @BeforeEach
  void setUp() {
    clock.setTo(TODAY.atTime(10, 0));
    user = fixtures.getDefaultUser();
    String uuid =
        familyService
            .createFamily(
                user.getUuid(),
                CreateFamilyRequest.builder().name("환급 가족").monthlyBudget(BigDecimal.ZERO).build())
            .getUuid();
    family = familyRepository.findByUuid(CustomUuid.from(uuid)).orElseThrow();
    hospital = fixtures.categories.category(family).name("병원비").build();
  }

  // ===== 등록 =====

  @Test
  @DisplayName("환급 없이 등록하면 환급액은 0, 날짜는 없고 실부담액은 결제 금액이다")
  void createWithoutRefund() {
    ExpenseResponse created = create("69200", null, null);

    assertRefund(created, "69200", "0", null, "69200");
    assertStored(created, "69200", "0", null);
  }

  @Test
  @DisplayName("환급액과 날짜를 함께 등록하면 둘 다 저장하고 결제 금액과 결제한 날짜는 그대로다")
  void createWithRefundAndDate() {
    ExpenseResponse created = create("69200", "49200", LocalDate.of(2026, 12, 1));

    assertRefund(created, "69200", "49200", LocalDate.of(2026, 12, 1), "20000");
    assertThat(created.getDate()).isEqualTo(PAID_AT);
    assertStored(created, "69200", "49200", LocalDate.of(2026, 12, 1));
  }

  @Test
  @DisplayName("환급액만 등록하면 한국 시간 오늘이 환급받은 날짜가 된다")
  void createWithRefundOnlyUsesToday() {
    assertRefund(create("69200", "49200", null), "69200", "49200", TODAY, "20000");
  }

  @Test
  @DisplayName("환급액 0 으로 등록하면 환급이 없는 지출이고, 날짜를 함께 보내거나 날짜만 보내면 거절한다")
  void createWithZeroRefund() {
    assertRefund(create("69200", "0", null), "69200", "0", null, "69200");

    assertRejected(ErrorCode.INVALID_EXPENSE_DATE, () -> create("69200", "0", TODAY));
    assertRejected(ErrorCode.INVALID_EXPENSE_DATE, () -> create("69200", null, TODAY));
  }

  @Test
  @DisplayName("결제 금액보다 큰 환급액이나 미래의 환급 날짜로 등록하면 거절한다")
  void createRejectsTooLargeRefundAndFutureDate() {
    assertRejected(ErrorCode.INVALID_REFUND_AMOUNT, () -> create("69200", "70000", null));
    assertRejected(ErrorCode.INVALID_REFUND_AMOUNT, () -> create("69200", "69200.01", null));
    assertRejected(
        ErrorCode.INVALID_EXPENSE_DATE, () -> create("69200", "49200", TODAY.plusDays(1)));
  }

  // ===== 수정 =====

  @Test
  @DisplayName("69,200원 지출에 환급액 49,200원을 적으면 실부담액이 20,000원이고 결제 금액과 날짜는 그대로다")
  void updateWritesRefund() {
    ExpenseResponse created = create("69200", null, null);

    ExpenseResponse updated = update(created, refund("49200", null));

    assertRefund(updated, "69200", "49200", TODAY, "20000");
    assertThat(updated.getDate()).isEqualTo(PAID_AT);
    assertStored(created, "69200", "49200", TODAY);
  }

  @Test
  @DisplayName("환급 값을 보내지 않은 수정은 저장된 환급액과 날짜를 유지한다")
  void updateWithoutRefundKeepsStoredRefund() {
    LocalDate refundedOn = LocalDate.of(2026, 11, 20);
    ExpenseResponse created = create("69200", "49200", refundedOn);

    ExpenseResponse updated =
        update(created, UpdateExpenseRequest.builder().description("설명만").build());

    assertRefund(updated, "69200", "49200", refundedOn, "20000");
  }

  @Test
  @DisplayName("저장된 값과 같은 환급액만 보내면 소수 자릿수가 달라도 날짜를 유지한다")
  void updateWithSameRefundKeepsDate() {
    LocalDate refundedOn = LocalDate.of(2026, 11, 20);
    ExpenseResponse created = create("69200", "49200", refundedOn);

    assertRefund(update(created, refund("49200.0", null)), "69200", "49200", refundedOn, "20000");
  }

  @Test
  @DisplayName("나눠 받아 환급액을 합계로 고치면 날짜가 오늘이 되고, 0 으로 고치면 환급이 없던 지출과 같다")
  void updateToTotalThenToZero() {
    ExpenseResponse created = create("69200", "30000", LocalDate.of(2026, 11, 20));

    assertRefund(update(created, refund("49200", null)), "69200", "49200", TODAY, "20000");
    assertRefund(update(created, refund("0", null)), "69200", "0", null, "69200");
    assertStored(created, "69200", "0", null);
  }

  @Test
  @DisplayName("환급 날짜만 보내면 환급액이 있을 때는 날짜만 바꾸고 없을 때는 거절한다")
  void updateDateOnly() {
    ExpenseResponse refunded = create("69200", "49200", null);
    final ExpenseResponse plain = create("10000", null, null);
    LocalDate newDate = LocalDate.of(2026, 11, 25);

    assertRefund(update(refunded, refund(null, newDate)), "69200", "49200", newDate, "20000");
    assertRejected(ErrorCode.INVALID_EXPENSE_DATE, () -> update(plain, refund(null, newDate)));
  }

  @Test
  @DisplayName("환급액 0 과 날짜를 함께 보내거나 미래의 날짜를 보내면 거절하고, 결제한 날짜보다 이른 날짜는 받는다")
  void updateDateRules() {
    ExpenseResponse created = create("69200", "49200", null);

    assertRejected(ErrorCode.INVALID_EXPENSE_DATE, () -> update(created, refund("0", TODAY)));
    assertRejected(
        ErrorCode.INVALID_EXPENSE_DATE, () -> update(created, refund("49200", TODAY.plusDays(1))));

    LocalDate beforePaid = PAID_AT.toLocalDate().minusDays(1);
    assertRefund(
        update(created, refund("49200", beforePaid)), "69200", "49200", beforePaid, "20000");
  }

  @Test
  @DisplayName("결제 금액 전액을 환급액으로 적으면 소수 금액이어도 실부담액 0 으로 저장된다")
  void fullRefund() {
    assertRefund(
        update(create("69200", null, null), refund("69200", null)), "69200", "69200", TODAY, "0");
    assertRefund(
        update(create("1234.50", null, null), refund("1234.5", null)),
        "1234.50",
        "1234.50",
        TODAY,
        "0");
  }

  @Test
  @DisplayName("결제 금액보다 큰 환급액과 환급액보다 작은 결제 금액은 거절하고 지출과 이력을 바꾸지 않는다")
  void rejectedUpdateChangesNothing() {
    LocalDate refundedOn = LocalDate.of(2026, 11, 20);
    ExpenseResponse created = create("69200", "49200", refundedOn);
    final LocalDateTime updatedAt = load(created).getUpdatedAt();
    clock.setTo(TODAY.atTime(11, 0));

    assertRejected(ErrorCode.INVALID_REFUND_AMOUNT, () -> update(created, refund("70000", null)));
    assertRejected(
        ErrorCode.INVALID_REFUND_AMOUNT,
        () -> update(created, UpdateExpenseRequest.builder().amount(won("40000")).build()));

    assertStored(created, "69200", "49200", refundedOn);
    assertThat(load(created).getUpdatedAt()).isEqualTo(updatedAt);
    assertThat(revisions(created)).isEmpty();
  }

  @Test
  @DisplayName("결제 금액과 환급액을 함께 고치면 둘 다 바꾼 뒤의 값으로 검사한다")
  void updateAmountAndRefundTogether() {
    ExpenseResponse created = create("69200", "49200", null);

    ExpenseResponse lowered =
        update(
            created,
            UpdateExpenseRequest.builder().amount(won("40000")).refundAmount(won("30000")).build());
    assertRefund(lowered, "40000", "30000", TODAY, "10000");

    ExpenseResponse raised =
        update(
            created,
            UpdateExpenseRequest.builder()
                .amount(won("100000"))
                .refundAmount(won("90000"))
                .build());
    assertRefund(raised, "100000", "90000", TODAY, "10000");
  }

  // ===== 이력과 정기 지출 =====

  @Test
  @DisplayName("환급만 고쳐도 고치기 전 환급액이 이력 한 줄로 남고 삭제도 지우기 전 환급액을 남긴다")
  void revisionsKeepPreviousRefund() {
    ExpenseResponse created = create("69200", null, null);
    clock.setTo(TODAY.atTime(11, 0));
    update(created, refund("49200", null));
    clock.setTo(TODAY.atTime(12, 0));
    expenseService.deleteExpense(
        user.getUuid(), family.getUuid(), CustomUuid.from(created.getUuid()));

    List<ExpenseRevision> revisions = revisions(created);
    assertThat(revisions).hasSize(2);
    assertThat(revisions.get(0).getRefundAmount()).isEqualByComparingTo("0");
    assertThat(revisions.get(1).getRefundAmount()).isEqualByComparingTo("49200");
    assertThat(revisions).allMatch(r -> r.getAmount().compareTo(won("69200")) == 0);
  }

  @Test
  @DisplayName("정기 지출이 만든 지출과 예산에서 뺀 지출에도 환급을 적고, 다음 달에 만들어지는 지출에는 환급이 없다")
  void recurringAndExcludedExpensesTakeRefund() {
    RecurringExpense template =
        recurringExpenseRepository.save(
            RecurringExpense.builder()
                .familyUuid(family.getUuid().getValue())
                .categoryUuid(hospital.getUuid().getValue())
                .userUuid(user.getUuid().getValue())
                .name("보험료")
                .amount(won("100000"))
                .dayOfMonth(5)
                .build());
    recurringExpenseGenerator.generate(family.getUuid(), template.getUuid());
    Expense december = onlyExpenseOf(2026, 12);

    ExpenseResponse refunded =
        expenseService.updateExpense(
            user.getUuid(), family.getUuid(), december.getUuid(), refund("30000", null));
    assertRefund(refunded, "100000", "30000", TODAY, "70000");
    assertThat(refunded.getRecurringExpenseUuid()).isEqualTo(template.getUuid().getValue());

    LocalDate nextMonth = LocalDate.of(2027, 1, 5);
    clock.setTo(nextMonth.atTime(1, 0));
    recurringExpenseGenerator.generate(family.getUuid(), template.getUuid());
    Expense january = onlyExpenseOf(2027, 1);
    assertThat(january.getRefundAmount()).isEqualByComparingTo("0");
    assertThat(january.getRefundedOn()).isNull();

    ExpenseResponse excluded = create("50000", null, null);
    update(excluded, UpdateExpenseRequest.builder().excludeFromBudget(true).build());
    ExpenseResponse excludedRefunded = update(excluded, refund("20000", nextMonth));
    assertRefund(excludedRefunded, "50000", "20000", nextMonth, "30000");
    assertThat(excludedRefunded.isExcludeFromBudget()).isTrue();
  }

  // ===== 도우미 =====

  private ExpenseResponse create(String amount, String refundAmount, LocalDate refundedOn) {
    return expenseService.createExpense(
        user.getUuid(),
        family.getUuid(),
        CreateExpenseRequest.builder()
            .categoryUuid(hospital.getUuid().getValue())
            .amount(won(amount))
            .description("병원")
            .date(PAID_AT)
            .refundAmount(won(refundAmount))
            .refundedOn(refundedOn)
            .build());
  }

  private ExpenseResponse update(ExpenseResponse target, UpdateExpenseRequest request) {
    return expenseService.updateExpense(
        user.getUuid(), family.getUuid(), CustomUuid.from(target.getUuid()), request);
  }

  private static UpdateExpenseRequest refund(String refundAmount, LocalDate refundedOn) {
    return UpdateExpenseRequest.builder()
        .refundAmount(won(refundAmount))
        .refundedOn(refundedOn)
        .build();
  }

  private static BigDecimal won(String value) {
    return value == null ? null : new BigDecimal(value);
  }

  private Expense load(ExpenseResponse response) {
    return expenseRepository.findByUuid(CustomUuid.from(response.getUuid())).orElseThrow();
  }

  private Expense onlyExpenseOf(int year, int month) {
    LocalDateTime start = LocalDate.of(year, month, 1).atStartOfDay();
    List<Expense> expenses =
        expenseRepository.findByFamilyUuidAndDateBetween(
            family.getUuid(), start, start.plusMonths(1).minusNanos(1_000_000));
    assertThat(expenses).hasSize(1);
    return expenses.getFirst();
  }

  private List<ExpenseRevision> revisions(ExpenseResponse response) {
    return revisionRepository.findAllByExpenseUuid(CustomUuid.from(response.getUuid()));
  }

  private static void assertRefund(
      ExpenseResponse actual,
      String amount,
      String refundAmount,
      LocalDate refundedOn,
      String netAmount) {
    assertThat(actual.getAmount()).isEqualByComparingTo(amount);
    assertThat(actual.getRefundAmount()).isEqualByComparingTo(refundAmount);
    assertThat(actual.getRefundedOn()).isEqualTo(refundedOn);
    assertThat(actual.getNetAmount()).isEqualByComparingTo(netAmount);
  }

  private void assertStored(
      ExpenseResponse target, String amount, String refundAmount, LocalDate refundedOn) {
    Expense stored = load(target);
    assertThat(stored.getAmount()).isEqualByComparingTo(amount);
    assertThat(stored.getDate()).isEqualTo(PAID_AT);
    assertThat(stored.getRefundAmount()).isEqualByComparingTo(refundAmount);
    assertThat(stored.getRefundedOn()).isEqualTo(refundedOn);
  }

  private static void assertRejected(ErrorCode expected, ThrowingCallable call) {
    assertThatThrownBy(call)
        .isInstanceOf(BusinessException.class)
        .extracting(e -> ((BusinessException) e).getErrorCode())
        .isEqualTo(expected);
  }
}
