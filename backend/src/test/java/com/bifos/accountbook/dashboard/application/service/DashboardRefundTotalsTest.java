package com.bifos.accountbook.dashboard.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.bifos.accountbook.budgetitem.application.dto.BudgetItemRequest;
import com.bifos.accountbook.budgetitem.application.service.BudgetItemService;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.dashboard.application.dto.BudgetSummaryResponse;
import com.bifos.accountbook.dashboard.application.dto.CategoryBreakdownItem;
import com.bifos.accountbook.dashboard.application.dto.CategoryBreakdownResponse;
import com.bifos.accountbook.dashboard.application.dto.DailyStat;
import com.bifos.accountbook.dashboard.application.dto.DailyStatsResponse;
import com.bifos.accountbook.dashboard.application.dto.MonthlyStatsResponse;
import com.bifos.accountbook.dashboard.application.dto.MonthlyTrendPoint;
import com.bifos.accountbook.dashboard.domain.repository.DashboardRepository;
import com.bifos.accountbook.expense.application.dto.CategoryExpenseStat;
import com.bifos.accountbook.expense.application.dto.CategoryExpenseSummaryResponse;
import com.bifos.accountbook.expense.application.dto.ExpenseSummarySearchRequest;
import com.bifos.accountbook.expense.application.dto.UpdateExpenseRequest;
import com.bifos.accountbook.expense.application.service.ExpenseService;
import com.bifos.accountbook.expense.domain.entity.Expense;
import com.bifos.accountbook.expense.domain.repository.ExpenseRepository;
import com.bifos.accountbook.family.application.dto.CreateFamilyRequest;
import com.bifos.accountbook.family.application.service.FamilyService;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.shared.MutableClock;
import com.bifos.accountbook.shared.TestFixturesSupport;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

/**
 * 11월에 결제한 지출의 환급을 12월에 적었을 때 백엔드의 지출 합계가 모두 결제한 달의 실부담액인지 본다.
 *
 * <p>11월 10일의 병원비 69,200원(환급 49,200원), 11월 20일의 식비 30,000원, 12월 3일의 병원비 5,000원으로 확인한다.
 */
@DisplayName("환급이 있는 지출의 합계")
@Import(MutableClock.Config.class)
class DashboardRefundTotalsTest extends TestFixturesSupport {

  private static final YearMonth NOVEMBER = YearMonth.of(2026, 11);
  private static final YearMonth DECEMBER = YearMonth.of(2026, 12);

  @Autowired private MutableClock clock;
  @Autowired private DashboardService dashboardService;
  @Autowired private DashboardRepository dashboardRepository;
  @Autowired private ExpenseRepository expenseRepository;
  @Autowired private ExpenseService expenseService;
  @Autowired private BudgetItemService budgetItemService;
  @Autowired private FamilyService familyService;
  @Autowired private FamilyRepository familyRepository;

  private User user;
  private Family family;
  private Category hospital;
  private Category food;
  private Expense refundTarget;

  @BeforeEach
  void setUp() {
    clock.setTo(LocalDateTime.of(2026, 12, 5, 10, 0));
    user = fixtures.getDefaultUser();
    String uuid =
        familyService
            .createFamily(
                user.getUuid(),
                CreateFamilyRequest.builder()
                    .name("환급 합계 가족")
                    .monthlyBudget(won("1000000"))
                    .build())
            .getUuid();
    family = familyRepository.findByUuid(CustomUuid.from(uuid)).orElseThrow();
    hospital = fixtures.categories.category(family).name("병원비").build();
    food = fixtures.categories.category(family).name("외식비").build();

    refundTarget = expense(hospital, "69200", LocalDateTime.of(2026, 11, 10, 14, 30));
    expense(food, "30000", LocalDateTime.of(2026, 11, 20, 12, 0));
    expense(hospital, "5000", LocalDateTime.of(2026, 12, 3, 12, 0));
  }

  @Test
  @DisplayName("환급을 적으면 결제한 달의 예산 사용액, 생활비, 카테고리별 예산 합계와 알림 기준 합계가 줄고 환급받은 달은 그대로다")
  void budgetTotalsUseNetAmount() {
    assertBudgetTotals(NOVEMBER, "99200");
    assertBudgetTotals(DECEMBER, "5000");

    refund(refundTarget, "49200");

    assertBudgetTotals(NOVEMBER, "50000");
    assertBudgetTotals(DECEMBER, "5000");
    assertThat(
            dashboardRepository.getMonthlyBudgetExpenseAmountsByCategory(
                family.getUuid(), 2026, 11))
        .hasEntrySatisfying(
            hospital.getUuid().getValue(), v -> assertThat(v).isEqualByComparingTo("20000"))
        .hasEntrySatisfying(
            food.getUuid().getValue(), v -> assertThat(v).isEqualByComparingTo("30000"));

    MonthlyStatsResponse stats =
        dashboardService.getMonthlyStats(user.getUuid(), family.getUuid(), 2026, 11);
    assertThat(stats.getRemainingBudget()).isEqualByComparingTo("950000");
  }

  @Test
  @DisplayName("예산 항목에 속한 카테고리의 환급은 항목 합계를 줄이고 생활비는 그대로다")
  void budgetItemTotalUsesNetAmount() {
    budgetItemService.createBudgetItem(
        user.getUuid(),
        family.getUuid(),
        new BudgetItemRequest("의료", won("100000"), List.of(hospital.getUuid().getValue())));

    refund(refundTarget, "49200");

    BudgetSummaryResponse summary =
        dashboardService.getBudgetSummary(user.getUuid(), family.getUuid(), 2026, 11);
    assertThat(summary.getItems().getFirst().getSpent()).isEqualByComparingTo("20000");
    assertThat(summary.getLiving().getSpent()).isEqualByComparingTo("30000");
    assertThat(summary.getTotal().getSpent()).isEqualByComparingTo("50000");
  }

  @Test
  @DisplayName("카테고리 요약과 전체 합계는 실부담액이고 실부담액이 큰 순서다")
  void categorySummaryUsesNetAmountAndOrder() {
    assertThat(categorySummary().getCategoryStats())
        .extracting(CategoryExpenseStat::getCategoryName)
        .containsExactly("병원비", "외식비");

    refund(refundTarget, "49200");

    CategoryExpenseSummaryResponse summary = categorySummary();
    assertThat(summary.getTotalExpense()).isEqualByComparingTo("50000");
    assertThat(summary.getCategoryStats())
        .extracting(CategoryExpenseStat::getCategoryName)
        .containsExactly("외식비", "병원비");
    CategoryExpenseStat hospitalStat = summary.getCategoryStats().get(1);
    assertThat(hospitalStat.getTotalAmount()).isEqualByComparingTo("20000");
    assertThat(hospitalStat.getPercentage()).isEqualTo(40.0);
    assertThat(hospitalStat.getCount()).isEqualTo(1);
  }

  @Test
  @DisplayName("월별 카테고리 분포는 이번 달과 앞 달을 모두 실부담액으로 비교한다")
  void categoryBreakdownUsesNetAmountForBothMonths() {
    refund(refundTarget, "49200");

    CategoryBreakdownResponse november = breakdown(NOVEMBER);
    assertThat(november.getTotalExpense()).isEqualByComparingTo("50000");
    assertThat(november.getItems())
        .extracting(CategoryBreakdownItem::getName)
        .containsExactly("외식비", "병원비");

    CategoryBreakdownItem decemberHospital = breakdown(DECEMBER).getItems().getFirst();
    assertThat(decemberHospital.getTotalAmount()).isEqualByComparingTo("5000");
    assertThat(decemberHospital.getPreviousAmount()).isEqualByComparingTo("20000");
    assertThat(decemberHospital.getDeltaPercent()).isEqualTo(-75.0);
  }

  @Test
  @DisplayName("하루 합계와 구성원별 하루 합계, 월별 추이는 결제한 날짜의 실부담액이다")
  void dailyAndTrendUseNetAmount() {
    refund(refundTarget, "49200");

    DailyStatsResponse november =
        dashboardService.getDailyStats(user.getUuid(), family.getUuid(), 2026, 11);
    DailyStat paidDay = november.getDailyStats().getFirst();
    assertThat(paidDay.getDate()).isEqualTo(LocalDate.of(2026, 11, 10));
    assertThat(paidDay.getExpense()).isEqualByComparingTo("20000");
    assertThat(paidDay.getMemberExpenses())
        .singleElement()
        .satisfies(member -> assertThat(member.getAmount()).isEqualByComparingTo("20000"));
    assertThat(november.getTotalExpense()).isEqualByComparingTo("50000");

    DailyStatsResponse december =
        dashboardService.getDailyStats(user.getUuid(), family.getUuid(), 2026, 12);
    assertThat(december.getDailyStats()).hasSize(1);
    assertThat(december.getTotalExpense()).isEqualByComparingTo("5000");

    List<MonthlyTrendPoint> points =
        dashboardService
            .getMonthlyTrend(user.getUuid(), family.getUuid(), NOVEMBER, DECEMBER)
            .getPoints();
    assertThat(points).hasSize(2);
    assertThat(points.get(0).getTotalExpense()).isEqualByComparingTo("50000");
    assertThat(points.get(1).getTotalExpense()).isEqualByComparingTo("5000");
  }

  @Test
  @DisplayName("정기 지출이 만든 지출과 예산에서 뺀 지출의 환급은 카테고리 합계만 줄이고 월 예산 사용액은 그대로다")
  void refundOnExpensesOutsideBudgetKeepsBudgetTotal() {
    Category insurance = fixtures.categories.category(family).name("보험").build();
    Expense recurring =
        fixtures
            .expenses
            .expense(family, insurance)
            .amount(won("100000"))
            .date(LocalDateTime.of(2026, 11, 5, 0, 0))
            .recurringExpenseUuid(CustomUuid.generate().getValue())
            .build();
    Expense excluded =
        fixtures
            .expenses
            .expense(family, insurance)
            .amount(won("50000"))
            .date(LocalDateTime.of(2026, 11, 6, 0, 0))
            .excludeFromBudget(true)
            .build();
    assertBudgetTotals(NOVEMBER, "99200");

    refund(recurring, "30000");
    refund(excluded, "20000");

    assertBudgetTotals(NOVEMBER, "99200");
    assertThat(categorySummary().getCategoryStats())
        .filteredOn(stat -> stat.getCategoryName().equals("보험"))
        .singleElement()
        .satisfies(stat -> assertThat(stat.getTotalAmount()).isEqualByComparingTo("100000"));
  }

  @Test
  @DisplayName("전액 환급받은 지출만 있는 달의 합계는 0 이고 비율 계산이 실패하지 않는다")
  void fullyRefundedMonthIsZero() {
    Expense october = expense(hospital, "69200", LocalDateTime.of(2026, 10, 10, 12, 0));
    refund(october, "69200");

    assertBudgetTotals(YearMonth.of(2026, 10), "0");
    CategoryBreakdownItem item = breakdown(YearMonth.of(2026, 10)).getItems().getFirst();
    assertThat(item.getTotalAmount()).isEqualByComparingTo("0");
    assertThat(item.getPercentage()).isZero();
    CategoryBreakdownItem november =
        breakdown(NOVEMBER).getItems().stream()
            .filter(i -> i.getName().equals("병원비"))
            .findFirst()
            .orElseThrow();
    assertThat(november.getDeltaPercent()).isNull();
  }

  /** 예산 합계를 내는 쿼리 셋(예산 요약, 생활비, 알림 기준)이 모두 같은 값인지 본다. 예산 항목이 없을 때만 쓴다. */
  private void assertBudgetTotals(YearMonth month, String expected) {
    CustomUuid familyUuid = family.getUuid();
    int year = month.getYear();
    int value = month.getMonthValue();
    assertThat(dashboardRepository.getMonthlyExpenseAmount(familyUuid, year, value))
        .as("%s 예산 합계", month)
        .isEqualByComparingTo(expected);
    assertThat(dashboardRepository.getMonthlyLivingExpenseAmount(familyUuid, year, value))
        .as("%s 생활비 합계", month)
        .isEqualByComparingTo(expected);
    assertThat(
            expenseRepository.sumAmountByFamilyUuidAndDateBetween(
                familyUuid,
                month.atDay(1).atStartOfDay(),
                month.plusMonths(1).atDay(1).atStartOfDay()))
        .as("%s 알림 기준 합계", month)
        .isEqualByComparingTo(expected);
  }

  private CategoryExpenseSummaryResponse categorySummary() {
    return dashboardService.getCategoryExpenseSummary(
        user.getUuid(),
        family.getUuid(),
        ExpenseSummarySearchRequest.withDefaults("2026-11-01", "2026-11-30", null));
  }

  private CategoryBreakdownResponse breakdown(YearMonth month) {
    return dashboardService.getCategoryBreakdown(
        user.getUuid(), family.getUuid(), month.getYear(), month.getMonthValue(), true);
  }

  private Expense expense(Category category, String amount, LocalDateTime date) {
    return fixtures.expenses.expense(family, category).amount(won(amount)).date(date).build();
  }

  private void refund(Expense target, String refundAmount) {
    expenseService.updateExpense(
        user.getUuid(),
        family.getUuid(),
        target.getUuid(),
        UpdateExpenseRequest.builder().refundAmount(won(refundAmount)).build());
  }

  private static BigDecimal won(String value) {
    return new BigDecimal(value);
  }
}
