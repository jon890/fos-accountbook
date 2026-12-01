package com.bifos.accountbook.monthlygoal.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bifos.accountbook.category.application.service.CategoryService;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.dashboard.domain.repository.DashboardRepository;
import com.bifos.accountbook.expense.application.service.ExpenseService;
import com.bifos.accountbook.expense.domain.entity.Expense;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.shared.AbstractControllerTest;
import com.bifos.accountbook.shared.MutableClock;
import com.bifos.accountbook.user.domain.entity.User;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/** 목표 대비 진행 (ADR-B30). 쓴 금액은 예산 대상 지출만 센다. */
@DisplayName("목표 대비 진행 API")
@Import(MutableClock.Config.class)
class MonthlyGoalProgressTest extends AbstractControllerTest {

  private static final String URL = "/api/v1/families/{familyUuid}/monthly-goals/{month}";
  private static final LocalDateTime NOV = LocalDateTime.of(2026, 11, 5, 12, 0);

  @Autowired private MutableClock clock;
  @Autowired private CategoryRepository categoryRepository;
  @Autowired private CategoryService categoryService;
  @Autowired private ExpenseService expenseService;
  @Autowired private DashboardRepository dashboardRepository;

  private User user;
  private Family family;

  @BeforeEach
  void setUp() {
    clock.setTo(LocalDateTime.of(2026, 11, 10, 10, 0));
    user = fixtures.getDefaultUser();
    family = fixtures.families.family().budget(new BigDecimal("1000000")).build();
    categoryRepository.save(
        Category.builder()
            .familyUuid(family.getUuid())
            .name("미분류")
            .type(CategoryType.EXPENSE)
            .isDefault(true)
            .build());
  }

  @Test
  @DisplayName("비율은 올림이고 80% 와 같으면 over80 이 거짓, 목표 0원은 percent 가 null 이다")
  void computesPercentAndFlags() throws Exception {
    Category eighty = category("외식");
    final Category justOver = category("카페");
    final Category exceeded = category("택시");
    final Category zero = category("간식");
    spend(eighty, "80000");
    spend(justOver, "80000.01");
    spend(exceeded, "15000");
    spend(zero, "3000");
    save(item(eighty, 100000), item(justOver, 100000), item(exceeded, 10000), item(zero, 0));

    progress("2026-11")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.version").value(1))
        .andExpect(jsonPath("$.data.items[0].categoryName").value("외식"))
        .andExpect(jsonPath("$.data.items[0].spent").value(80000))
        .andExpect(jsonPath("$.data.items[0].remaining").value(20000))
        .andExpect(jsonPath("$.data.items[0].over").value(0))
        .andExpect(jsonPath("$.data.items[0].percent").value(80))
        .andExpect(jsonPath("$.data.items[0].over80").value(false))
        .andExpect(jsonPath("$.data.items[0].over100").value(false))
        .andExpect(jsonPath("$.data.items[1].percent").value(81))
        .andExpect(jsonPath("$.data.items[1].over80").value(true))
        .andExpect(jsonPath("$.data.items[1].remaining").value(19999.99))
        .andExpect(jsonPath("$.data.items[2].percent").value(150))
        .andExpect(jsonPath("$.data.items[2].over100").value(true))
        .andExpect(jsonPath("$.data.items[2].over").value(5000))
        .andExpect(jsonPath("$.data.items[2].remaining").value(0))
        .andExpect(jsonPath("$.data.items[3].percent").value(nullValue()))
        .andExpect(jsonPath("$.data.items[3].over80").value(true))
        .andExpect(jsonPath("$.data.items[3].over100").value(true))
        .andExpect(jsonPath("$.data.items[3].over").value(3000));
  }

  @Test
  @DisplayName("거래 제외, 카테고리 제외, 반복지출 생성, 지운 지출은 쓴 금액에서 빠진다")
  void spentCountsOnlyBudgetTarget() throws Exception {
    Category food = category("외식");
    final Category cafe = category("카페");
    spend(food, "10000");
    fixtures
        .expenses
        .expense(family, food)
        .amount(new BigDecimal("500"))
        .date(NOV)
        .excludeFromBudget(true)
        .build();
    fixtures
        .expenses
        .expense(family, food)
        .amount(new BigDecimal("700"))
        .date(NOV)
        .recurringExpenseUuid("recurring")
        .build();
    Expense deleted = spend(food, "900");
    expenseService.deleteExpense(user.getUuid(), family.getUuid(), deleted.getUuid());
    spend(cafe, "4000");
    save(item(food, 50000), item(cafe, 50000));

    cafe.setExcludeFromBudget(true);
    categoryRepository.save(cafe);

    progress("2026-11")
        .andExpect(jsonPath("$.data.items[0].spent").value(10000))
        .andExpect(jsonPath("$.data.items[1].spent").value(0));
  }

  @Test
  @DisplayName("지운 카테고리의 항목은 이름이 null 이고 쓴 금액이 0 이다. 지난 달도 읽고 목표 없는 달은 빈 항목이다")
  void deletedCategoryPastMonthAndEmpty() throws Exception {
    Category food = category("외식");
    final Category cafe = category("카페");
    spend(cafe, "4000");
    save(item(food, 50000), item(cafe, 50000));
    categoryService.deleteCategory(user.getUuid(), family.getUuid(), cafe.getUuid().getValue());

    clock.setTo(LocalDateTime.of(2027, 1, 3, 9, 0));
    progress("2026-11")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items[1].categoryName").value(nullValue()))
        .andExpect(jsonPath("$.data.items[1].spent").value(0));
    progress("2026-10")
        .andExpect(jsonPath("$.data.version").value(0))
        .andExpect(jsonPath("$.data.items.length()").value(0));
  }

  @Test
  @DisplayName("카테고리별 예산 대상 합의 전체 합이 예산 합계와 같다")
  void categorySumsMatchBudgetTotal() {
    Category food = category("외식");
    Category cafe = category("카페");
    spend(food, "12345.67");
    spend(cafe, "1000");
    fixtures
        .expenses
        .expense(family, cafe)
        .amount(new BigDecimal("300"))
        .date(NOV)
        .recurringExpenseUuid("recurring")
        .build();

    BigDecimal sum =
        dashboardRepository
            .getMonthlyBudgetExpenseAmountsByCategory(family.getUuid(), 2026, 11)
            .values()
            .stream()
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    assertThat(sum)
        .isEqualByComparingTo(
            dashboardRepository.getMonthlyExpenseAmount(family.getUuid(), 2026, 11))
        .isEqualByComparingTo("13345.67");
  }

  private Category category(String name) {
    return fixtures.categories.category(family).name(name).build();
  }

  private Expense spend(Category category, String amount) {
    return fixtures
        .expenses
        .expense(family, category)
        .amount(new BigDecimal(amount))
        .date(NOV)
        .build();
  }

  private static Map<String, Object> item(Category category, long amount) {
    Map<String, Object> item = new LinkedHashMap<>();
    item.put("categoryUuid", category.getUuid().getValue());
    item.put("amount", amount);
    item.put("reason", "근거");
    return item;
  }

  @SafeVarargs
  private void save(Map<String, Object>... items) throws Exception {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("expectedVersion", 0);
    body.put("items", new ArrayList<>(List.of(items)));
    mockMvc
        .perform(
            put(URL, family.getUuid().getValue(), "2026-11")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
        .andExpect(status().isOk());
  }

  private ResultActions progress(String month) throws Exception {
    return mockMvc.perform(get(URL + "/progress", family.getUuid().getValue(), month));
  }
}
