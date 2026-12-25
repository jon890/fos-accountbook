package com.bifos.accountbook.category.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.bifos.accountbook.budgetitem.application.dto.BudgetItemRequest;
import com.bifos.accountbook.budgetitem.application.service.BudgetItemService;
import com.bifos.accountbook.category.application.dto.UpdateCategoryRequest;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.category.domain.value.CategoryStatus;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.expense.application.dto.CreateExpenseRequest;
import com.bifos.accountbook.expense.application.dto.UpdateExpenseRequest;
import com.bifos.accountbook.expense.application.service.ExpenseService;
import com.bifos.accountbook.family.application.dto.CreateFamilyRequest;
import com.bifos.accountbook.family.application.service.FamilyService;
import com.bifos.accountbook.income.application.dto.CreateIncomeRequest;
import com.bifos.accountbook.income.application.dto.UpdateIncomeRequest;
import com.bifos.accountbook.income.application.service.IncomeService;
import com.bifos.accountbook.monthlygoal.application.dto.MonthlyGoalResponse;
import com.bifos.accountbook.monthlygoal.application.dto.ReplaceMonthlyGoalRequest;
import com.bifos.accountbook.monthlygoal.application.service.MonthlyGoalService;
import com.bifos.accountbook.recurring.application.dto.RecurringExpenseDto;
import com.bifos.accountbook.recurring.application.service.RecurringExpenseGenerator;
import com.bifos.accountbook.recurring.application.service.RecurringExpenseService;
import com.bifos.accountbook.recurring.application.service.RecurringIncomeService;
import com.bifos.accountbook.recurring.application.service.RecurringIncomeService.Settings;
import com.bifos.accountbook.recurring.domain.value.RecurringIncomeSchedule;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.utils.BusinessTime;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import com.bifos.accountbook.user.domain.repository.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 카테고리 삭제가 커밋하기 전에 시작한 등록과 수정이 삭제된 카테고리에 거래를 남기지 않는지 본다. H2 와 MySQL 테스트가 같은 시나리오를 물려받는다.
 *
 * <p>MySQL 의 REPEATABLE READ 에서는 가족 잠금을 기다리기 전에 읽은 스냅샷이 남으므로 H2 만으로는 확인되지 않는다.
 */
abstract class CategoryDeleteRaceScenarios {

  /** 겹친 쓰기가 잠금에 닿을 때까지 삭제 커밋을 미루는 시간. H2 의 기본 잠금 제한(1초)보다 짧다. */
  private static final long OVERLAP_MILLIS = 500;

  private static final BigDecimal AMOUNT = new BigDecimal("1000");
  private static final BigDecimal NEW_AMOUNT = new BigDecimal("2000");
  private static final LocalDateTime DATE = LocalDateTime.of(2026, 11, 5, 12, 0);

  @Autowired private UserRepository userRepository;
  @Autowired private FamilyService familyService;
  @Autowired private CategoryService categoryService;
  @Autowired private CategoryRepository categoryRepository;
  @Autowired private ExpenseService expenseService;
  @Autowired private IncomeService incomeService;
  @Autowired private RecurringExpenseService recurringExpenseService;
  @Autowired private RecurringExpenseGenerator recurringExpenseGenerator;
  @Autowired private RecurringIncomeService recurringIncomeService;
  @Autowired private BudgetItemService budgetItemService;
  @Autowired private MonthlyGoalService monthlyGoalService;
  @Autowired private TransactionTemplate transactionTemplate;
  @Autowired protected JdbcTemplate jdbcTemplate;

  protected CustomUuid familyUuid;
  private CustomUuid ownerUuid;
  private CustomUuid expenseCategory;
  private CustomUuid incomeCategory;

  @BeforeEach
  void setUpFamily() {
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
    familyUuid = newFamily();
    expenseCategory = newCategory(familyUuid, CategoryType.EXPENSE);
    incomeCategory = newCategory(familyUuid, CategoryType.INCOME);
    // 삭제가 커밋되기 전의 목록을 캐시에 둔다
    categoryService.getFamilyCategoriesEntity(familyUuid);
  }

  @Test
  @DisplayName("지출 등록이 카테고리 삭제와 겹치면 CATEGORY_NOT_FOUND 로 거절하고 지출을 남기지 않는다")
  void createExpense() throws Exception {
    assertRejected(deleteWhile(expenseCategory, () -> registerExpense(expenseCategory)));
    assertThat(countIn("expenses", expenseCategory)).isZero();
  }

  @Test
  @DisplayName("지출의 카테고리 변경이 그 카테고리 삭제와 겹치면 CATEGORY_NOT_FOUND 로 거절한다")
  void changeExpenseCategory() throws Exception {
    CustomUuid original = defaultCategory(CategoryType.EXPENSE);
    CustomUuid expense = registerExpense(original);

    assertRejected(
        deleteWhile(
            expenseCategory,
            () ->
                expenseService.updateExpense(
                    ownerUuid,
                    familyUuid,
                    expense,
                    new UpdateExpenseRequest(
                        expenseCategory.getValue(),
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null))));
    assertThat(categoryOf("expenses", expense)).isEqualTo(original.getValue());
  }

  @Test
  @DisplayName("지출 금액 수정이 그 지출의 카테고리 삭제와 겹쳐도 지출은 기본 카테고리로 옮겨진다")
  void changeExpenseAmount() throws Exception {
    CustomUuid expense = registerExpense(expenseCategory);

    assertThat(
            deleteWhile(
                expenseCategory,
                () ->
                    expenseService.updateExpense(
                        ownerUuid,
                        familyUuid,
                        expense,
                        new UpdateExpenseRequest(
                            null, NEW_AMOUNT, null, null, null, null, null, null, null))))
        .isNull();
    assertMovedWithNewAmount("expenses", expense, CategoryType.EXPENSE);
  }

  @Test
  @DisplayName("수입 등록이 카테고리 삭제와 겹치면 CATEGORY_NOT_FOUND 로 거절하고 수입을 남기지 않는다")
  void createIncome() throws Exception {
    assertRejected(deleteWhile(incomeCategory, () -> registerIncome(incomeCategory)));
    assertThat(countIn("incomes", incomeCategory)).isZero();
  }

  @Test
  @DisplayName("수입의 카테고리 변경이 그 카테고리 삭제와 겹치면 CATEGORY_NOT_FOUND 로 거절한다")
  void changeIncomeCategory() throws Exception {
    CustomUuid original = defaultCategory(CategoryType.INCOME);
    CustomUuid income = registerIncome(original);

    assertRejected(
        deleteWhile(
            incomeCategory,
            () ->
                incomeService.updateIncome(
                    ownerUuid,
                    familyUuid,
                    income,
                    new UpdateIncomeRequest(incomeCategory.getValue(), null, null, null))));
    assertThat(categoryOf("incomes", income)).isEqualTo(original.getValue());
  }

  @Test
  @DisplayName("수입 금액 수정이 그 수입의 카테고리 삭제와 겹쳐도 수입은 기본 카테고리로 옮겨진다")
  void changeIncomeAmount() throws Exception {
    CustomUuid income = registerIncome(incomeCategory);

    assertThat(
            deleteWhile(
                incomeCategory,
                () ->
                    incomeService.updateIncome(
                        ownerUuid,
                        familyUuid,
                        income,
                        new UpdateIncomeRequest(null, NEW_AMOUNT, null, null))))
        .isNull();
    assertMovedWithNewAmount("incomes", income, CategoryType.INCOME);
  }

  @Test
  @DisplayName("반복 지출 등록이 카테고리 삭제와 겹치면 CATEGORY_NOT_FOUND 로 거절하고 설정을 남기지 않는다")
  void createRecurringExpense() throws Exception {
    assertRejected(deleteWhile(expenseCategory, () -> registerRecurringExpense(expenseCategory)));
    assertThat(countIn("recurring_expenses", expenseCategory)).isZero();
  }

  @Test
  @DisplayName("반복 지출의 카테고리 변경이 그 카테고리 삭제와 겹치면 CATEGORY_NOT_FOUND 로 거절한다")
  void changeRecurringExpenseCategory() throws Exception {
    CustomUuid original = defaultCategory(CategoryType.EXPENSE);
    CustomUuid recurring = registerRecurringExpense(original);

    assertRejected(
        deleteWhile(
            expenseCategory,
            () ->
                recurringExpenseService.update(
                    ownerUuid,
                    familyUuid,
                    recurring,
                    RecurringExpenseDto.Update.builder()
                        .categoryUuid(expenseCategory.getValue())
                        .build())));
    assertThat(categoryOf("recurring_expenses", recurring)).isEqualTo(original.getValue());
  }

  @Test
  @DisplayName("반복 지출 금액 수정이 그 설정의 카테고리 삭제와 겹쳐도 설정은 기본 카테고리로 옮겨진다")
  void changeRecurringExpenseAmount() throws Exception {
    CustomUuid recurring = registerRecurringExpense(expenseCategory);

    assertThat(
            deleteWhile(
                expenseCategory,
                () ->
                    recurringExpenseService.update(
                        ownerUuid,
                        familyUuid,
                        recurring,
                        RecurringExpenseDto.Update.builder().amount(NEW_AMOUNT).build())))
        .isNull();
    assertMovedWithNewAmount("recurring_expenses", recurring, CategoryType.EXPENSE);
  }

  @Test
  @DisplayName("반복 지출의 자동 등록이 카테고리 삭제와 겹치면 기본 카테고리로 지출을 만든다")
  void generateRecurringExpense() throws Exception {
    CustomUuid recurring = registerRecurringExpense(expenseCategory);
    // 등록한 다음 날부터 적용되므로, 오늘 기록할 예정일이 있도록 이번 달 1일부터 적용한 설정으로 바꾼다
    jdbcTemplate.update(
        "UPDATE recurring_expenses SET day_of_month = 1, effective_from = ? WHERE uuid = ?",
        LocalDate.now(BusinessTime.ZONE).withDayOfMonth(1),
        recurring.getValue());

    assertThat(
            deleteWhile(
                expenseCategory,
                () ->
                    assertThat(recurringExpenseGenerator.generate(familyUuid, recurring)).isTrue()))
        .isNull();
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT category_uuid FROM expenses WHERE recurring_expense_uuid = ?",
                String.class,
                recurring.getValue()))
        .isEqualTo(defaultCategory(CategoryType.EXPENSE).getValue());
  }

  @Test
  @DisplayName("반복 수입 등록이 카테고리 삭제와 겹치면 CATEGORY_NOT_FOUND 로 거절하고 설정을 남기지 않는다")
  void createRecurringIncome() throws Exception {
    assertRejected(deleteWhile(incomeCategory, () -> registerRecurringIncome(incomeCategory)));
    assertThat(countIn("recurring_incomes", incomeCategory)).isZero();
  }

  @Test
  @DisplayName("반복 수입의 카테고리 변경이 그 카테고리 삭제와 겹치면 CATEGORY_NOT_FOUND 로 거절한다")
  void changeRecurringIncomeCategory() throws Exception {
    CustomUuid original = defaultCategory(CategoryType.INCOME);
    CustomUuid recurring = registerRecurringIncome(original);

    assertRejected(
        deleteWhile(
            incomeCategory,
            () ->
                recurringIncomeService.update(
                    ownerUuid,
                    familyUuid,
                    recurring,
                    new Settings(incomeCategory, null, null, null))));
    assertThat(categoryOf("recurring_incomes", recurring)).isEqualTo(original.getValue());
  }

  @Test
  @DisplayName("반복 수입 금액 수정이 그 설정의 카테고리 삭제와 겹쳐도 설정은 기본 카테고리로 옮겨진다")
  void changeRecurringIncomeAmount() throws Exception {
    CustomUuid recurring = registerRecurringIncome(incomeCategory);

    assertThat(
            deleteWhile(
                incomeCategory,
                () ->
                    recurringIncomeService.update(
                        ownerUuid,
                        familyUuid,
                        recurring,
                        new Settings(null, null, NEW_AMOUNT, null))))
        .isNull();
    assertMovedWithNewAmount("recurring_incomes", recurring, CategoryType.INCOME);
  }

  @Test
  @DisplayName("다른 가족의 카테고리로 지출, 수입, 반복 지출을 등록하면 CATEGORY_NOT_FOUND 로 거절한다")
  void rejectsOtherFamilyCategory() {
    CustomUuid otherFamily = newFamily();
    CustomUuid otherExpense = newCategory(otherFamily, CategoryType.EXPENSE);
    CustomUuid otherIncome = newCategory(otherFamily, CategoryType.INCOME);

    assertRejected(catchThrowable(() -> registerExpense(otherExpense)));
    assertRejected(catchThrowable(() -> registerIncome(otherIncome)));
    assertRejected(catchThrowable(() -> registerRecurringExpense(otherExpense)));
  }

  @Test
  @DisplayName("카테고리 삭제가 수정이 커밋하기 전에 시작해도 지운 카테고리가 되살아나지 않는다")
  void deleteDuringCategoryUpdate() throws Exception {
    try (var executor = Executors.newSingleThreadExecutor()) {
      Future<Throwable> deletion =
          transactionTemplate.execute(
              tx -> {
                renameCategory();
                Future<Throwable> future =
                    executor.submit(
                        () ->
                            catchThrowable(
                                () ->
                                    categoryService.deleteCategory(
                                        ownerUuid, familyUuid, expenseCategory.getValue())));
                waitForOverlap(future);
                return future;
              });
      assertThat(deletion.get(10, TimeUnit.SECONDS)).isNull();
    }
    assertCategoryDeleted();
  }

  @Test
  @DisplayName("카테고리 수정이 그 카테고리 삭제와 겹치면 CATEGORY_NOT_FOUND 로 거절한다")
  void updateCategoryDuringDelete() throws Exception {
    assertRejected(deleteWhile(expenseCategory, this::renameCategory));
    assertCategoryDeleted();
  }

  @Test
  @DisplayName("예산 항목 등록이 카테고리 삭제와 겹치면 CATEGORY_NOT_FOUND 로 거절하고 항목을 남기지 않는다")
  void createBudgetItem() throws Exception {
    Throwable failure = deleteWhile(expenseCategory, () -> registerBudgetItem(expenseCategory));

    assertThat(countIn("budget_item_categories", expenseCategory)).isZero();
    assertRejected(failure);
    assertThat(budgetItemService.getBudgetItems(ownerUuid, familyUuid)).isEmpty();
  }

  @Test
  @DisplayName("예산 항목 수정이 새로 넣을 카테고리 삭제와 겹치면 CATEGORY_NOT_FOUND 로 거절하고 항목을 그대로 둔다")
  void changeBudgetItemCategory() throws Exception {
    CustomUuid original = defaultCategory(CategoryType.EXPENSE);
    CustomUuid item = registerBudgetItem(original);

    Throwable failure =
        deleteWhile(
            expenseCategory,
            () ->
                budgetItemService.updateBudgetItem(
                    ownerUuid,
                    familyUuid,
                    item,
                    budgetItemRequest(NEW_AMOUNT, original, expenseCategory)));

    assertThat(countIn("budget_item_categories", expenseCategory)).isZero();
    assertRejected(failure);
    assertThat(budgetItemService.getBudgetItems(ownerUuid, familyUuid))
        .singleElement()
        .satisfies(
            found -> {
              assertThat(found.getMonthlyLimit()).isEqualByComparingTo(AMOUNT);
              assertThat(found.getCategoryUuids()).containsExactly(original.getValue());
            });
  }

  @Test
  @DisplayName("월 목표 저장이 새로 넣을 카테고리 삭제와 겹치면 CATEGORY_NOT_FOUND 로 거절하고 목표를 남기지 않는다")
  void createMonthlyGoal() throws Exception {
    Throwable failure = deleteWhile(expenseCategory, () -> saveMonthlyGoal(0, AMOUNT));

    assertThat(countIn("monthly_goal_items", expenseCategory)).isZero();
    assertRejected(failure);
    assertThat(savedGoal().getVersion()).isZero();
  }

  @Test
  @DisplayName("월 목표의 금액 변경이 그 카테고리 삭제와 겹치면 CATEGORY_NOT_FOUND 로 거절하고 옛 목표를 둔다")
  void changeMonthlyGoalAmount() throws Exception {
    saveMonthlyGoal(0, AMOUNT);

    Throwable failure = deleteWhile(expenseCategory, () -> saveMonthlyGoal(1, NEW_AMOUNT));

    assertGoal(1, AMOUNT);
    assertRejected(failure);
  }

  @Test
  @DisplayName("월 목표에서 그대로 둔 항목은 그 카테고리 삭제와 겹쳐도 보존한다")
  void keepUnchangedMonthlyGoalItem() throws Exception {
    saveMonthlyGoal(0, AMOUNT);

    assertThat(deleteWhile(expenseCategory, () -> saveMonthlyGoal(1, AMOUNT))).isNull();
    assertGoal(2, AMOUNT);
  }

  /**
   * 카테고리를 지우고 커밋하기 전에 다른 스레드에서 쓰기를 시작한다. 쓰기가 던진 예외를 돌려주고, 성공했으면 null 이다.
   *
   * <p>삭제가 커밋한 뒤 캐시를 비우기 전에 쓰기가 끝나게 해, 캐시에 남은 지운 카테고리를 쓰는지도 본다.
   */
  private Throwable deleteWhile(CustomUuid categoryUuid, ThrowingCallable write) throws Exception {
    try (var executor = Executors.newSingleThreadExecutor()) {
      Future<Throwable> pending =
          transactionTemplate.execute(
              tx -> {
                AtomicReference<Future<Throwable>> started = new AtomicReference<>();
                // 서비스보다 먼저 등록해 캐시를 비우는 afterCommit 보다 먼저 불린다
                TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                      @Override
                      public void afterCommit() {
                        waitForOverlap(started.get());
                      }
                    });
                categoryService.deleteCategory(ownerUuid, familyUuid, categoryUuid.getValue());
                started.set(executor.submit(() -> catchThrowable(write)));
                waitForOverlap(started.get());
                return started.get();
              });
      return pending.get(10, TimeUnit.SECONDS);
    }
  }

  private static void waitForOverlap(Future<Throwable> future) {
    try {
      future.get(OVERLAP_MILLIS, TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      // 쓰기가 삭제의 잠금을 기다린다
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    } catch (ExecutionException e) {
      throw new IllegalStateException(e);
    }
  }

  private static void assertRejected(Throwable failure) {
    assertThat(failure)
        .isInstanceOfSatisfying(
            BusinessException.class,
            e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CATEGORY_NOT_FOUND));
  }

  private void assertMovedWithNewAmount(String table, CustomUuid uuid, CategoryType type) {
    assertThat(categoryOf(table, uuid)).isEqualTo(defaultCategory(type).getValue());
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT amount FROM " + table + " WHERE uuid = ?",
                BigDecimal.class,
                uuid.getValue()))
        .isEqualByComparingTo(NEW_AMOUNT);
  }

  private int countIn(String table, CustomUuid categoryUuid) {
    return jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM " + table + " WHERE category_uuid = ?",
        Integer.class,
        categoryUuid.getValue());
  }

  private String categoryOf(String table, CustomUuid uuid) {
    return jdbcTemplate.queryForObject(
        "SELECT category_uuid FROM " + table + " WHERE uuid = ?", String.class, uuid.getValue());
  }

  private CustomUuid defaultCategory(CategoryType type) {
    return categoryRepository.getDefaultCategoryByFamily(familyUuid, type).orElseThrow().getUuid();
  }

  private CustomUuid newFamily() {
    return CustomUuid.from(
        familyService
            .createFamily(ownerUuid, CreateFamilyRequest.builder().name("경합 가족").build())
            .getUuid());
  }

  private CustomUuid newCategory(CustomUuid family, CategoryType type) {
    return categoryRepository
        .save(
            Category.builder()
                .familyUuid(family)
                .name("경합-" + UUID.randomUUID())
                .type(type)
                .build())
        .getUuid();
  }

  private void renameCategory() {
    categoryService.updateCategory(
        ownerUuid,
        familyUuid,
        expenseCategory.getValue(),
        new UpdateCategoryRequest("새 이름", null, null, null));
  }

  private void assertCategoryDeleted() {
    assertThat(categoryRepository.findByUuid(expenseCategory).orElseThrow().getStatus())
        .isEqualTo(CategoryStatus.DELETED);
  }

  private CustomUuid registerBudgetItem(CustomUuid categoryUuid) {
    return CustomUuid.from(
        budgetItemService
            .createBudgetItem(ownerUuid, familyUuid, budgetItemRequest(AMOUNT, categoryUuid))
            .getUuid());
  }

  private static BudgetItemRequest budgetItemRequest(BigDecimal limit, CustomUuid... categories) {
    return new BudgetItemRequest(
        "경합", limit, List.of(categories).stream().map(CustomUuid::getValue).toList());
  }

  private void saveMonthlyGoal(int expectedVersion, BigDecimal amount) {
    monthlyGoalService.replaceMonthlyGoal(
        ownerUuid,
        familyUuid,
        YearMonth.now(BusinessTime.ZONE),
        new ReplaceMonthlyGoalRequest(
            expectedVersion,
            List.of(new ReplaceMonthlyGoalRequest.Item(expenseCategory.getValue(), amount, "경합"))));
  }

  private MonthlyGoalResponse savedGoal() {
    return monthlyGoalService.getMonthlyGoal(
        ownerUuid, familyUuid, YearMonth.now(BusinessTime.ZONE));
  }

  private void assertGoal(int version, BigDecimal amount) {
    MonthlyGoalResponse goal = savedGoal();
    assertThat(goal.getVersion()).isEqualTo(version);
    assertThat(goal.getItems())
        .singleElement()
        .satisfies(
            item -> {
              assertThat(item.getCategoryUuid()).isEqualTo(expenseCategory.getValue());
              assertThat(item.getAmount()).isEqualByComparingTo(amount);
            });
  }

  private CustomUuid registerExpense(CustomUuid categoryUuid) {
    return CustomUuid.from(
        expenseService
            .createExpense(
                ownerUuid,
                familyUuid,
                new CreateExpenseRequest(
                    categoryUuid.getValue(), AMOUNT, "경합", DATE, null, null, null, null))
            .getUuid());
  }

  private CustomUuid registerIncome(CustomUuid categoryUuid) {
    return CustomUuid.from(
        incomeService
            .createIncome(
                ownerUuid,
                familyUuid,
                new CreateIncomeRequest(categoryUuid.getValue(), AMOUNT, "경합", DATE))
            .getUuid());
  }

  private CustomUuid registerRecurringExpense(CustomUuid categoryUuid) {
    return CustomUuid.from(
        recurringExpenseService
            .create(
                ownerUuid,
                familyUuid,
                RecurringExpenseDto.Create.builder()
                    .categoryUuid(categoryUuid.getValue())
                    .name("경합")
                    .amount(AMOUNT)
                    .dayOfMonth(5)
                    .build())
            .getUuid());
  }

  private CustomUuid registerRecurringIncome(CustomUuid categoryUuid) {
    return CustomUuid.from(
        recurringIncomeService
            .create(
                ownerUuid,
                familyUuid,
                new Settings(categoryUuid, "경합", AMOUNT, new RecurringIncomeSchedule(5)))
            .uuid());
  }
}
