package com.bifos.accountbook.config.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("연동 토큰 허용 목록")
class ApiTokenAccessPolicyTest {

  private static final String FAMILY = "11111111-1111-1111-1111-111111111111";
  private static final String ITEM = "22222222-2222-2222-2222-222222222222";

  private final ApiTokenAccessPolicy policy = new ApiTokenAccessPolicy();

  @ParameterizedTest(name = "{0} {1} 은 허용한다")
  @CsvSource({
    "GET, /api/v1/families",
    "GET, /api/v1/families/" + FAMILY + "/categories",
    "GET, /api/v1/families/" + FAMILY + "/budget-items",
    "GET, /api/v1/families/" + FAMILY + "/dashboard/budget-summary",
    "GET, /api/v1/families/" + FAMILY + "/expenses",
    "POST, /api/v1/families/" + FAMILY + "/expenses",
    "GET, /api/v1/families/" + FAMILY + "/expenses/" + ITEM,
    "PUT, /api/v1/families/" + FAMILY + "/expenses/" + ITEM,
    "DELETE, /api/v1/families/" + FAMILY + "/expenses/" + ITEM,
    "GET, /api/v1/families/" + FAMILY + "/payment-methods",
    "POST, /api/v1/families/" + FAMILY + "/payment-methods",
    "POST, /api/v1/families/" + FAMILY + "/card-transactions",
    "POST, /api/v1/families/" + FAMILY + "/card-transactions/preview",
    "GET, /api/v1/families/" + FAMILY + "/incomes",
    "POST, /api/v1/families/" + FAMILY + "/incomes",
    "GET, /api/v1/families/" + FAMILY + "/incomes/" + ITEM,
    "PUT, /api/v1/families/" + FAMILY + "/incomes/" + ITEM,
    "DELETE, /api/v1/families/" + FAMILY + "/incomes/" + ITEM,
    "GET, /api/v1/families/" + FAMILY + "/recurring-expenses",
    "PUT, /api/v1/families/" + FAMILY + "/recurring-expenses/" + ITEM,
    "POST, /api/v1/families/" + FAMILY + "/recurring-expenses/" + ITEM + "/confirm",
    "GET, /api/v1/families/" + FAMILY + "/recurring-incomes",
    "PUT, /api/v1/families/" + FAMILY + "/recurring-incomes/" + ITEM,
    "GET, /api/v1/families/" + FAMILY + "/dashboard/budget-total-as-of",
    "GET, /api/v1/families/" + FAMILY + "/monthly-goals/2026-12",
    "PUT, /api/v1/families/" + FAMILY + "/monthly-goals/2026-12",
    "GET, /api/v1/families/" + FAMILY + "/monthly-goals/2026-12/progress"
  })
  void allowedRequests(String method, String uri) {
    assertThat(policy.isAllowed(method, uri)).as("%s %s 는 허용 목록에 있어야 한다", method, uri).isTrue();
  }

  @ParameterizedTest(name = "{0} {1} 은 거부한다")
  @CsvSource({
    "DELETE, /api/v1/families/" + FAMILY,
    "POST, /api/v1/families",
    "GET, /api/v1/users/me/api-tokens",
    "POST, /api/v1/families/" + FAMILY + "/categories",
    "GET, /api/v1/families/" + FAMILY + "/expenses-extra",
    "PATCH, /api/v1/families/" + FAMILY + "/expenses/" + ITEM,
    "PUT, /api/v1/families/" + FAMILY + "/payment-methods/" + ITEM,
    "DELETE, /api/v1/families/" + FAMILY + "/payment-methods/" + ITEM,
    "GET, /api/v1/families/" + FAMILY + "/payment-methods/" + ITEM,
    "PUT, /api/v1/families/" + FAMILY + "/payment-methods",
    "GET, /api/v1/families/" + FAMILY + "/payment-methods-extra",
    "GET, /api/v1/families/" + FAMILY + "/card-transactions",
    "DELETE, /api/v1/families/" + FAMILY + "/card-transactions",
    "GET, /api/v1/families/" + FAMILY + "/card-transactions/preview",
    "POST, /api/v1/families/" + FAMILY + "/card-transactions/" + ITEM,
    "GET, /api/v1/families/" + FAMILY + "/dashboard/stats/monthly",
    "GET, /api/v1/families/" + FAMILY + "/dashboard/stats/monthly-trend",
    "GET, /api/v1/families/" + FAMILY + "/dashboard/stats/category-breakdown",
    "GET, /api/v1/families/" + FAMILY + "/dashboard/expenses/by-category",
    "GET, /api/v1/families/" + FAMILY + "/dashboard/daily-stats",
    "GET, /api/v1/families/" + FAMILY + "/dashboard/budget-summary/" + ITEM,
    "POST, /api/v1/families/" + FAMILY + "/dashboard/budget-summary",
    "POST, /api/v1/families/" + FAMILY + "/budget-items",
    "GET, /api/v1/families/" + FAMILY + "/budget-items/" + ITEM,
    "PUT, /api/v1/families/" + FAMILY + "/budget-items/" + ITEM,
    "DELETE, /api/v1/families/" + FAMILY + "/budget-items/" + ITEM,
    "GET, /api/v1/families/" + FAMILY + "/budget-items-extra",
    "POST, /api/v1/families/" + FAMILY + "/recurring-expenses",
    "POST, /api/v1/families/" + FAMILY + "/recurring-incomes",
    "PUT, /api/v1/families/" + FAMILY + "/recurring-incomes",
    "GET, /api/v1/families/" + FAMILY + "/recurring-incomes/" + ITEM,
    "DELETE, /api/v1/families/" + FAMILY + "/recurring-incomes/" + ITEM,
    "GET, /api/v1/families/" + FAMILY + "/recurring-incomes-extra",
    "PUT, /api/v1/families/" + FAMILY + "/recurring-incomes/" + ITEM + "/runs",
    "DELETE, /api/v1/families/" + FAMILY + "/recurring-expenses/" + ITEM,
    "GET, /api/v1/families/" + FAMILY + "/recurring-expenses/" + ITEM,
    "GET, /api/v1/families/" + FAMILY + "/recurring-expenses/monthly-total",
    "GET, /api/v1/families/" + FAMILY + "/recurring-expenses/" + ITEM + "/confirm",
    "POST, /api/v1/families/" + FAMILY + "/recurring-expenses/" + ITEM + "/confirm/extra",
    "GET, /api/v1/families/" + FAMILY + "/recurring-expenses-extra",
    "PUT, /api/v1/families/" + FAMILY + "/recurring-expenses-extra/" + ITEM,
    "POST, /api/v1/families/" + FAMILY + "/monthly-goals/2026-12",
    "DELETE, /api/v1/families/" + FAMILY + "/monthly-goals/2026-12",
    "GET, /api/v1/families/" + FAMILY + "/monthly-goals",
    "PUT, /api/v1/families/" + FAMILY + "/monthly-goals/2026-12/progress",
    "GET, /api/v1/families/" + FAMILY + "/monthly-goals/2026-12/items",
    "POST, /api/v1/families/" + FAMILY + "/dashboard/budget-total-as-of",
    "GET, /api/v1/families/" + FAMILY + "/dashboard/budget-total-as-of/extra"
  })
  void deniedRequests(String method, String uri) {
    assertThat(policy.isAllowed(method, uri)).as("%s %s 는 허용 목록 밖이어야 한다", method, uri).isFalse();
  }
}
