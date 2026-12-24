package com.bifos.accountbook.expense.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.bifos.accountbook.category.application.service.CategoryService;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.expense.application.dto.CreateExpenseRequest;
import com.bifos.accountbook.expense.application.dto.ExpenseResponse;
import com.bifos.accountbook.expense.application.dto.UpdateExpenseRequest;
import com.bifos.accountbook.expense.domain.entity.Expense;
import com.bifos.accountbook.expense.domain.entity.ExpenseRevision;
import com.bifos.accountbook.expense.domain.repository.ExpenseRepository;
import com.bifos.accountbook.expense.domain.repository.ExpenseRevisionRepository;
import com.bifos.accountbook.expense.domain.value.ExpenseStatus;
import com.bifos.accountbook.family.application.dto.CreateFamilyRequest;
import com.bifos.accountbook.family.application.dto.FamilyResponse;
import com.bifos.accountbook.family.application.service.FamilyService;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.recurring.application.service.RecurringExpenseGenerator;
import com.bifos.accountbook.recurring.domain.entity.RecurringExpense;
import com.bifos.accountbook.recurring.domain.repository.RecurringExpenseRepository;
import com.bifos.accountbook.shared.MutableClock;
import com.bifos.accountbook.shared.TestFixturesSupport;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

/** 지출 쓰기가 가족 잠금 뒤 정한 시각 하나로 감사 시각과 고치기 전 값을 남기는지 본다 (ADR-B31). */
@DisplayName("지출 이력 기록")
@Import(MutableClock.Config.class)
class ExpenseRevisionTest extends TestFixturesSupport {

  private static final LocalDateTime T0 = LocalDateTime.of(2026, 11, 10, 10, 0, 0, 123_456_789);
  private static final LocalDateTime T0_MILLIS =
      LocalDateTime.of(2026, 11, 10, 10, 0, 0, 123_000_000);

  @Autowired private MutableClock clock;
  @Autowired private ExpenseService expenseService;
  @Autowired private CategoryService categoryService;
  @Autowired private FamilyService familyService;
  @Autowired private FamilyRepository familyRepository;
  @Autowired private ExpenseRepository expenseRepository;
  @Autowired private ExpenseRevisionRepository revisionRepository;
  @Autowired private RecurringExpenseGenerator recurringExpenseGenerator;
  @Autowired private RecurringExpenseRepository recurringExpenseRepository;

  private User user;
  private Family family;
  private Category food;
  private Category cafe;

  @BeforeEach
  void setUp() {
    clock.setTo(T0);
    user = fixtures.getDefaultUser();
    FamilyResponse created =
        familyService.createFamily(
            user.getUuid(),
            CreateFamilyRequest.builder().name("이력 가족").monthlyBudget(BigDecimal.ZERO).build());
    family = familyRepository.findByUuid(CustomUuid.from(created.getUuid())).orElseThrow();
    food = fixtures.categories.category(family).name("식비").build();
    cafe = fixtures.categories.category(family).name("카페").build();
  }

  @Test
  @DisplayName("만들기는 이력을 남기지 않고 만든 시각과 수정 시각이 밀리초로 내린 시계 값이다")
  void createUsesClockWithoutRevision() {
    ExpenseResponse created = create(food, "1000");

    Expense expense = load(created);
    assertThat(expense.getCreatedAt()).isEqualTo(T0_MILLIS);
    assertThat(expense.getUpdatedAt()).isEqualTo(T0_MILLIS);
    assertThat(revisionRepository.findAllByExpenseUuid(expense.getUuid())).isEmpty();
    assertThat(cutoff()).isEqualTo(T0_MILLIS);
  }

  @Test
  @DisplayName("금액, 설명만, 달, 예산 제외를 고치고 지우면 바꾸기 직전 값이 바꾼 시각과 함께 한 줄씩 남는다")
  void updatesAndDeleteLeaveRevisions() {
    ExpenseResponse created = create(food, "1000");
    final LocalDateTime originalDate = load(created).getDate();
    CustomUuid uuid = CustomUuid.from(created.getUuid());

    clock.advance(Duration.ofMinutes(1));
    update(
        uuid,
        new UpdateExpenseRequest(
            null, new BigDecimal("2000"), null, null, null, null, null, null, null));
    clock.advance(Duration.ofMinutes(1));
    update(uuid, new UpdateExpenseRequest(null, null, "설명만", null, null, null, null, null, null));
    clock.advance(Duration.ofMinutes(1));
    update(
        uuid,
        new UpdateExpenseRequest(
            null, null, null, LocalDateTime.of(2026, 10, 31, 12, 0), null, null, null, null, null));
    clock.advance(Duration.ofMinutes(1));
    update(uuid, new UpdateExpenseRequest(null, null, null, null, true, null, null, null, null));
    clock.advance(Duration.ofMinutes(1));
    expenseService.deleteExpense(user.getUuid(), family.getUuid(), uuid);

    List<ExpenseRevision> revisions = revisionRepository.findAllByExpenseUuid(uuid);
    assertThat(revisions).hasSize(5);
    assertThat(revisions)
        .extracting(ExpenseRevision::getChangedAt)
        .containsExactly(
            T0_MILLIS.plusMinutes(1),
            T0_MILLIS.plusMinutes(2),
            T0_MILLIS.plusMinutes(3),
            T0_MILLIS.plusMinutes(4),
            T0_MILLIS.plusMinutes(5));
    assertThat(revisions.get(0).getAmount()).isEqualByComparingTo("1000");
    assertThat(revisions.get(1).getAmount()).isEqualByComparingTo("2000");
    assertThat(revisions.get(2).getDate()).isEqualTo(originalDate);
    assertThat(revisions.get(3).getDate()).isEqualTo(LocalDateTime.of(2026, 10, 31, 12, 0));
    assertThat(revisions.get(3).isExcludeFromBudget()).isFalse();
    assertThat(revisions.get(4).isExcludeFromBudget()).isTrue();
    assertThat(revisions.get(4).getStatus()).isEqualTo(ExpenseStatus.ACTIVE);
    assertThat(revisions).allMatch(r -> r.getFamilyUuid().equals(family.getUuid()));

    Expense deleted = expenseRepository.findByUuid(uuid).orElseThrow();
    assertThat(deleted.getStatus()).isEqualTo(ExpenseStatus.DELETED);
    assertThat(deleted.getUpdatedAt()).isEqualTo(T0_MILLIS.plusMinutes(5));
    assertThat(deleted.getCreatedAt()).isEqualTo(T0_MILLIS);
  }

  @Test
  @DisplayName("카테고리를 지우면 옮긴 지출마다 환급액이 담긴 한 줄이 남고 수정 시각이 바꾼 시각이다")
  void categoryDeleteLeavesRevisionPerMovedExpense() {
    ExpenseResponse first = create(cafe, "3000");
    ExpenseResponse second = create(cafe, "4000");
    for (ExpenseResponse response : List.of(first, second)) {
      update(
          CustomUuid.from(response.getUuid()),
          UpdateExpenseRequest.builder().refundAmount(new BigDecimal("1000")).build());
    }
    final ExpenseResponse other = create(food, "5000");

    clock.advance(Duration.ofHours(1));
    categoryService.deleteCategory(user.getUuid(), family.getUuid(), cafe.getUuid().getValue());

    LocalDateTime moved = T0_MILLIS.plusHours(1);
    for (ExpenseResponse response : List.of(first, second)) {
      List<ExpenseRevision> revisions =
          revisionRepository.findAllByExpenseUuid(CustomUuid.from(response.getUuid()));
      assertThat(revisions).hasSize(2);
      ExpenseRevision beforeMove = revisions.getLast();
      assertThat(beforeMove.getCategoryUuid()).isEqualTo(cafe.getUuid());
      assertThat(beforeMove.getChangedAt()).isEqualTo(moved);
      assertThat(beforeMove.getRefundAmount()).isEqualByComparingTo("1000");
      Expense expense = load(response);
      assertThat(expense.getCategoryUuid()).isNotEqualTo(cafe.getUuid());
      assertThat(expense.getUpdatedAt()).isEqualTo(moved);
    }
    assertThat(revisionRepository.findAllByExpenseUuid(CustomUuid.from(other.getUuid()))).isEmpty();
  }

  @Test
  @DisplayName("같은 시계 눈금의 연속 쓰기는 상한 다음 밀리초를 받는다")
  void sameTickWritesGetIncreasingTimes() {
    ExpenseResponse first = create(food, "1000");
    ExpenseResponse second = create(food, "2000");
    update(
        CustomUuid.from(first.getUuid()),
        new UpdateExpenseRequest(
            null, new BigDecimal("1500"), null, null, null, null, null, null, null));

    assertThat(load(first).getCreatedAt()).isEqualTo(T0_MILLIS);
    assertThat(load(second).getCreatedAt()).isEqualTo(T0_MILLIS.plusNanos(1_000_000));
    assertThat(load(first).getUpdatedAt()).isEqualTo(T0_MILLIS.plusNanos(2_000_000));
    assertThat(revisionRepository.findAllByExpenseUuid(CustomUuid.from(first.getUuid())))
        .extracting(ExpenseRevision::getChangedAt)
        .containsExactly(T0_MILLIS.plusNanos(2_000_000));
    assertThat(cutoff()).isEqualTo(T0_MILLIS.plusNanos(2_000_000));
  }

  @Test
  @DisplayName("서버 시계가 뒤로 가도 쓰기 시각은 상한 다음 밀리초다")
  void clockGoingBackwardStillMovesForward() {
    ExpenseResponse first = create(food, "1000");
    clock.advance(Duration.ofSeconds(-30));
    ExpenseResponse second = create(food, "2000");

    assertThat(load(first).getCreatedAt()).isEqualTo(T0_MILLIS);
    assertThat(load(second).getCreatedAt()).isEqualTo(T0_MILLIS.plusNanos(1_000_000));
  }

  @Test
  @DisplayName("반복지출 생성은 이력 없이 상한을 올린다")
  void recurringGenerationAdvancesCutoff() {
    RecurringExpense template =
        recurringExpenseRepository.save(
            RecurringExpense.builder()
                .familyUuid(family.getUuid().getValue())
                .categoryUuid(food.getUuid().getValue())
                .userUuid(user.getUuid().getValue())
                .name("구독")
                .amount(new BigDecimal("9900"))
                .dayOfMonth(10)
                .build());

    clock.advance(Duration.ofMinutes(10));
    boolean generated =
        recurringExpenseGenerator.generate(template, "2026-11", LocalDate.of(2026, 11, 10));

    assertThat(generated).isTrue();
    assertThat(cutoff()).isEqualTo(T0_MILLIS.plusMinutes(10));
  }

  private ExpenseResponse create(Category category, String amount) {
    return expenseService.createExpense(
        user.getUuid(),
        family.getUuid(),
        new CreateExpenseRequest(
            category.getUuid().getValue(),
            new BigDecimal(amount),
            "지출",
            null,
            null,
            null,
            null,
            null));
  }

  private void update(CustomUuid uuid, UpdateExpenseRequest request) {
    expenseService.updateExpense(user.getUuid(), family.getUuid(), uuid, request);
  }

  private Expense load(ExpenseResponse response) {
    return expenseRepository.findByUuid(CustomUuid.from(response.getUuid())).orElseThrow();
  }

  private LocalDateTime cutoff() {
    return familyRepository.findByUuid(family.getUuid()).orElseThrow().getExpenseHistoryCutoff();
  }
}
