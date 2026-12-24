package com.bifos.accountbook.dashboard.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.bifos.accountbook.budgetitem.application.dto.BudgetItemRequest;
import com.bifos.accountbook.budgetitem.application.service.BudgetItemService;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.dashboard.application.dto.BudgetSummaryResponse;
import com.bifos.accountbook.dashboard.application.dto.BudgetTotalAsOfResponse;
import com.bifos.accountbook.dashboard.application.dto.MonthlyStatsResponse;
import com.bifos.accountbook.expense.application.dto.CreateExpenseRequest;
import com.bifos.accountbook.expense.application.dto.ExpenseResponse;
import com.bifos.accountbook.expense.application.dto.ExpenseSummarySearchRequest;
import com.bifos.accountbook.expense.application.dto.UpdateExpenseRequest;
import com.bifos.accountbook.expense.application.service.ExpenseService;
import com.bifos.accountbook.expense.domain.repository.ExpenseHistoryGuaranteeRepository;
import com.bifos.accountbook.expense.domain.repository.ExpenseRepository;
import com.bifos.accountbook.family.application.dto.CreateFamilyRequest;
import com.bifos.accountbook.family.application.service.FamilyService;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.paymentmethod.application.dto.PaymentMethodRequest;
import com.bifos.accountbook.paymentmethod.application.service.PaymentMethodService;
import com.bifos.accountbook.shared.MutableClock;
import com.bifos.accountbook.shared.TestFixturesSupport;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

/**
 * 결제수단이 합계를 바꾸지 않는지 본다.
 *
 * <p>결제수단이 없던 때의 합계를 숫자로 적어 두고, 결제수단을 넣고 바꾸고 비우고 지운 뒤에도 같은 숫자인지 확인한다. 11월의 병원비 69,200원(환급 49,200원)은
 * 예산 항목에 속하고 외식비 30,000원은 생활비다.
 */
@DisplayName("결제수단이 있는 지출의 합계")
@Import(MutableClock.Config.class)
class DashboardPaymentMethodTotalsTest extends TestFixturesSupport {

  private static final LocalDateTime T0 = LocalDateTime.of(2026, 11, 25, 10, 0);
  private static final YearMonth NOVEMBER = YearMonth.of(2026, 11);

  /** 결제수단이 없던 때의 11월 합계. */
  private static final Map<String, String> TOTALS =
      Map.of(
          "예산 사용액", "50000",
          "생활비", "30000",
          "의료 항목", "20000",
          "월 통계 지출", "50000",
          "남은 예산", "950000",
          "카테고리 요약", "50000",
          "카테고리 분포", "50000",
          "일별 합계", "50000",
          "알림 기준", "50000",
          "지금 시각 합계", "50000");

  @Autowired private MutableClock clock;
  @Autowired private DashboardService dashboardService;
  @Autowired private ExpenseService expenseService;
  @Autowired private ExpenseRepository expenseRepository;
  @Autowired private ExpenseHistoryGuaranteeRepository guaranteeRepository;
  @Autowired private BudgetItemService budgetItemService;
  @Autowired private PaymentMethodService paymentMethodService;
  @Autowired private FamilyService familyService;
  @Autowired private FamilyRepository familyRepository;

  private User user;
  private CustomUuid familyUuid;
  private Category hospital;
  private Category food;
  private String card;
  private String cash;

  @BeforeEach
  void setUp() {
    clock.setTo(T0);
    user = fixtures.getDefaultUser();
    familyUuid =
        CustomUuid.from(
            familyService
                .createFamily(
                    user.getUuid(),
                    CreateFamilyRequest.builder()
                        .name("결제수단 합계 가족")
                        .monthlyBudget(new BigDecimal("1000000"))
                        .build())
                .getUuid());
    Family family = familyRepository.findByUuid(familyUuid).orElseThrow();
    hospital = fixtures.categories.category(family).name("병원비").build();
    food = fixtures.categories.category(family).name("외식비").build();
    budgetItemService.createBudgetItem(
        user.getUuid(),
        familyUuid,
        new BudgetItemRequest(
            "의료", new BigDecimal("100000"), List.of(hospital.getUuid().getValue())));
    guaranteeRepository.start(T0.minusHours(1));
    card = paymentMethod("생활비 카드");
    cash = paymentMethod("현금");
  }

  @Test
  @DisplayName("환급이 있는 지출에 결제수단을 넣고, 바꾸고, 비워도 월 합계와 예산 사용액, 시각 당시 합계가 넣기 전과 같다")
  void changingPaymentMethodKeepsTotals() {
    clock.setTo(T0.plusMinutes(1));
    final CustomUuid refunded = create(hospital, "69200", null);
    create(food, "30000", null);
    updateAt(2, refunded, UpdateExpenseRequest.builder().refundAmount(new BigDecimal("49200")));
    assertThat(totals()).isEqualTo(TOTALS);

    updateAt(3, refunded, UpdateExpenseRequest.builder().paymentMethodUuid(card));
    assertThat(totals()).as("결제수단을 넣은 뒤").isEqualTo(TOTALS);
    updateAt(4, refunded, UpdateExpenseRequest.builder().paymentMethodUuid(cash));
    assertThat(totals()).as("결제수단을 바꾼 뒤").isEqualTo(TOTALS);
    updateAt(5, refunded, UpdateExpenseRequest.builder().clearPaymentMethod(true));
    assertThat(totals()).as("결제수단을 비운 뒤").isEqualTo(TOTALS);

    clock.setTo(T0.plusMinutes(6));
    assertTotalAsOf(0, "0");
    assertTotalAsOf(1, "99200");
    assertTotalAsOf(2, "50000");
    assertTotalAsOf(3, "50000");
    assertTotalAsOf(4, "50000");
    assertTotalAsOf(5, "50000");
  }

  @Test
  @DisplayName("결제수단을 고른 채 등록하고 그 결제수단의 이름을 바꾸거나 삭제해도 합계와 지출의 금액, 날짜, 메모가 그대로다")
  void managingPaymentMethodKeepsTotalsAndExpenses() {
    clock.setTo(T0.plusMinutes(1));
    CustomUuid refunded = create(hospital, "69200", card);
    create(food, "30000", card);
    updateAt(2, refunded, UpdateExpenseRequest.builder().refundAmount(new BigDecimal("49200")));
    assertThat(totals()).isEqualTo(TOTALS);
    final ExpenseResponse before = expenseService.getExpense(user.getUuid(), familyUuid, refunded);

    clock.setTo(T0.plusMinutes(3));
    paymentMethodService.renamePaymentMethod(
        user.getUuid(), familyUuid, CustomUuid.from(card), new PaymentMethodRequest("공용 카드"));
    assertThat(totals()).as("이름을 바꾼 뒤").isEqualTo(TOTALS);
    clock.setTo(T0.plusMinutes(4));
    paymentMethodService.deletePaymentMethod(user.getUuid(), familyUuid, CustomUuid.from(card));
    assertThat(totals()).as("삭제한 뒤").isEqualTo(TOTALS);

    assertThat(expenseService.getExpense(user.getUuid(), familyUuid, refunded))
        .usingRecursiveComparison()
        .ignoringFields("paymentMethodName")
        .isEqualTo(before);
    clock.setTo(T0.plusMinutes(5));
    assertTotalAsOf(1, "99200");
    assertTotalAsOf(2, "50000");
    assertTotalAsOf(4, "50000");
  }

  private Map<String, String> totals() {
    CustomUuid userUuid = user.getUuid();
    final BudgetSummaryResponse budget =
        dashboardService.getBudgetSummary(userUuid, familyUuid, 2026, 11);
    final MonthlyStatsResponse stats =
        dashboardService.getMonthlyStats(userUuid, familyUuid, 2026, 11);
    BudgetTotalAsOfResponse now =
        dashboardService.getBudgetTotalAsOf(userUuid, familyUuid, NOVEMBER, null);
    assertThat(now.isTracked()).isTrue();

    Map<String, BigDecimal> values = new TreeMap<>();
    values.put("예산 사용액", budget.getTotal().getSpent());
    values.put("생활비", budget.getLiving().getSpent());
    values.put("의료 항목", budget.getItems().getFirst().getSpent());
    values.put("월 통계 지출", stats.getMonthlyExpense());
    values.put("남은 예산", stats.getRemainingBudget());
    values.put(
        "카테고리 요약",
        dashboardService
            .getCategoryExpenseSummary(
                userUuid,
                familyUuid,
                ExpenseSummarySearchRequest.withDefaults("2026-11-01", "2026-11-30", null))
            .getTotalExpense());
    values.put(
        "카테고리 분포",
        dashboardService
            .getCategoryBreakdown(userUuid, familyUuid, 2026, 11, false)
            .getTotalExpense());
    values.put(
        "일별 합계", dashboardService.getDailyStats(userUuid, familyUuid, 2026, 11).getTotalExpense());
    values.put(
        "알림 기준",
        expenseRepository.sumAmountByFamilyUuidAndDateBetween(
            familyUuid,
            NOVEMBER.atDay(1).atStartOfDay(),
            NOVEMBER.plusMonths(1).atDay(1).atStartOfDay()));
    values.put("지금 시각 합계", now.getTotal());

    Map<String, String> plain = new TreeMap<>();
    values.forEach((name, value) -> plain.put(name, value.stripTrailingZeros().toPlainString()));
    return plain;
  }

  /** 분 단위 변경 사이의 30초 뒤 시각으로 11월 합계를 확인한다. */
  private void assertTotalAsOf(int minutes, String expected) {
    BudgetTotalAsOfResponse response =
        dashboardService.getBudgetTotalAsOf(
            user.getUuid(),
            familyUuid,
            NOVEMBER,
            T0.plusMinutes(minutes).plusSeconds(30).atZone(MutableClock.ZONE).toOffsetDateTime());
    assertThat(response.isTracked()).as("tracked at +%d분", minutes).isTrue();
    assertThat(response.getTotal()).as("total at +%d분 30초", minutes).isEqualByComparingTo(expected);
  }

  private CustomUuid create(Category category, String amount, String paymentMethodUuid) {
    return CustomUuid.from(
        expenseService
            .createExpense(
                user.getUuid(),
                familyUuid,
                CreateExpenseRequest.builder()
                    .categoryUuid(category.getUuid().getValue())
                    .amount(new BigDecimal(amount))
                    .description("지출")
                    .date(LocalDateTime.of(2026, 11, 10, 14, 30))
                    .paymentMethodUuid(paymentMethodUuid)
                    .build())
            .getUuid());
  }

  private void updateAt(
      int minutes,
      CustomUuid expenseUuid,
      UpdateExpenseRequest.UpdateExpenseRequestBuilder request) {
    clock.setTo(T0.plusMinutes(minutes));
    expenseService.updateExpense(user.getUuid(), familyUuid, expenseUuid, request.build());
  }

  private String paymentMethod(String name) {
    return paymentMethodService
        .addPaymentMethod(user.getUuid(), familyUuid, new PaymentMethodRequest(name))
        .getUuid();
  }
}
