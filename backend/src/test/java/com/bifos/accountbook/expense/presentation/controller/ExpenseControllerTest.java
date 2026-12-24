package com.bifos.accountbook.expense.presentation.controller;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.expense.application.dto.CreateExpenseRequest;
import com.bifos.accountbook.expense.application.dto.UpdateExpenseRequest;
import com.bifos.accountbook.expense.domain.entity.Expense;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.shared.AbstractControllerTest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

@DisplayName("ExpenseController 통합 테스트")
class ExpenseControllerTest extends AbstractControllerTest {

  @Test
  @DisplayName("수입 카테고리로 지출을 생성하면 CT005를 반환한다")
  void createExpense_FailsWhenCategoryTypeIsIncome() throws Exception {
    Family family = fixtures.getDefaultFamily();
    Category incomeCategory =
        fixtures
            .categories
            .category(family)
            .name("지출 생성용 수입 카테고리")
            .type(CategoryType.INCOME)
            .build();
    CreateExpenseRequest request =
        new CreateExpenseRequest(
            incomeCategory.getUuid().getValue(),
            BigDecimal.valueOf(10000),
            "잘못된 카테고리 지출",
            null,
            false,
            null,
            null,
            null);

    mockMvc
        .perform(
            post("/api/v1/families/{familyUuid}/expenses", family.getUuid().getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("CT005"));
  }

  @Test
  @DisplayName("수입 카테고리로 지출을 수정하면 CT005를 반환한다")
  void updateExpense_FailsWhenCategoryTypeIsIncome() throws Exception {
    Family family = fixtures.getDefaultFamily();
    Category expenseCategory = fixtures.getDefaultCategory();
    Category incomeCategory =
        fixtures
            .categories
            .category(family)
            .name("지출 수정용 수입 카테고리")
            .type(CategoryType.INCOME)
            .build();
    Expense expense = fixtures.expenses.expense(family, expenseCategory).build();
    UpdateExpenseRequest request =
        new UpdateExpenseRequest(
            incomeCategory.getUuid().getValue(), null, null, null, null, null, null, null, null);

    mockMvc
        .perform(
            put(
                    "/api/v1/families/{familyUuid}/expenses/{expenseUuid}",
                    family.getUuid().getValue(),
                    expense.getUuid().getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("CT005"));
  }

  @Test
  @DisplayName("환급을 함께 등록하면 등록, 단건, 목록 응답에 환급액, 환급받은 날짜, 실부담액이 있다")
  void refundFieldsInCreateGetAndList() throws Exception {
    Family family = fixtures.getDefaultFamily();
    Category category = fixtures.getDefaultCategory();
    String body =
        """
        {"categoryUuid": "%s", "amount": 69200, "date": "2026-03-10T12:00:00",
         "refundAmount": 49200, "refundedOn": "2026-03-20"}
        """
            .formatted(category.getUuid().getValue());

    String created =
        mockMvc
            .perform(
                post("/api/v1/families/{familyUuid}/expenses", family.getUuid().getValue())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.amount").value(69200))
            .andExpect(jsonPath("$.data.refundAmount").value(49200))
            .andExpect(jsonPath("$.data.refundedOn").value("2026-03-20"))
            .andExpect(jsonPath("$.data.netAmount").value(20000))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String uuid = objectMapper.readTree(created).at("/data/uuid").asText();

    mockMvc
        .perform(
            get(
                "/api/v1/families/{familyUuid}/expenses/{expenseUuid}",
                family.getUuid().getValue(),
                uuid))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.refundAmount").value(49200.0))
        .andExpect(jsonPath("$.data.refundedOn").value("2026-03-20"))
        .andExpect(jsonPath("$.data.netAmount").value(20000.0));
    list(family)
        .andExpect(jsonPath("$.data.items[0].amount").value(69200.0))
        .andExpect(jsonPath("$.data.items[0].refundAmount").value(49200.0))
        .andExpect(jsonPath("$.data.items[0].refundedOn").value("2026-03-20"))
        .andExpect(jsonPath("$.data.items[0].netAmount").value(20000.0));
  }

  @Test
  @DisplayName("환급이 없는 지출은 환급액 0, 날짜 null, 실부담액이 결제 금액이다")
  void expenseWithoutRefund() throws Exception {
    Family family = fixtures.getDefaultFamily();
    fixtures
        .expenses
        .expense(family, fixtures.getDefaultCategory())
        .amount(new BigDecimal("1000"))
        .build();

    list(family)
        .andExpect(jsonPath("$.data.items[0].amount").value(1000.0))
        .andExpect(jsonPath("$.data.items[0].refundAmount").value(0.0))
        .andExpect(jsonPath("$.data.items[0].refundedOn").value(nullValue()))
        .andExpect(jsonPath("$.data.items[0].netAmount").value(1000.0));
  }

  @Test
  @DisplayName("결제 금액보다 큰 환급액으로 고치면 400 과 E005, 이유를 돌려준다")
  void refundOverAmountReturnsE005() throws Exception {
    Family family = fixtures.getDefaultFamily();
    Expense expense = refundableExpense(family);

    update(family, expense, "{\"refundAmount\": 70000}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("E005"))
        .andExpect(jsonPath("$.message").value("환급액은 결제 금액보다 클 수 없습니다"));
    update(family, expense, "{\"amount\": 40000}")
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("E005"));
  }

  @Test
  @DisplayName("음수, 소수 셋째 자리, 정수 11자리 환급액과 날짜가 아닌 환급 날짜는 400 이다")
  void malformedRefundIsRejected() throws Exception {
    Family family = fixtures.getDefaultFamily();
    Expense expense = refundableExpense(family);

    for (String body :
        List.of(
            "{\"refundAmount\": -1}",
            "{\"refundAmount\": 1.234}",
            "{\"refundAmount\": 12345678901}",
            "{\"refundedOn\": \"2026-02-30\"}",
            "{\"refundedOn\": \"어제\"}")) {
      update(family, expense, body).andExpect(status().isBadRequest());
    }
    list(family).andExpect(jsonPath("$.data.items[0].refundAmount").value(49200.0));
  }

  private Expense refundableExpense(Family family) {
    return fixtures
        .expenses
        .expense(family, fixtures.getDefaultCategory())
        .amount(new BigDecimal("69200"))
        .refund(new BigDecimal("49200"), LocalDate.of(2026, 3, 20))
        .build();
  }

  private ResultActions list(Family family) throws Exception {
    return mockMvc
        .perform(get("/api/v1/families/{familyUuid}/expenses", family.getUuid().getValue()))
        .andExpect(status().isOk());
  }

  private ResultActions update(Family family, Expense expense, String body) throws Exception {
    return mockMvc.perform(
        put(
                "/api/v1/families/{familyUuid}/expenses/{expenseUuid}",
                family.getUuid().getValue(),
                expense.getUuid().getValue())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }
}
