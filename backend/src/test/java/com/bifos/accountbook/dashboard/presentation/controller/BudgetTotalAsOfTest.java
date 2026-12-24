package com.bifos.accountbook.dashboard.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bifos.accountbook.category.application.service.CategoryService;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.expense.application.dto.CreateExpenseRequest;
import com.bifos.accountbook.expense.application.dto.UpdateExpenseRequest;
import com.bifos.accountbook.expense.application.service.ExpenseService;
import com.bifos.accountbook.expense.domain.repository.ExpenseHistoryGuaranteeRepository;
import com.bifos.accountbook.family.application.dto.CreateFamilyRequest;
import com.bifos.accountbook.family.application.service.FamilyService;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.shared.AbstractControllerTest;
import com.bifos.accountbook.shared.MutableClock;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** 시각 당시 예산 합계 API (ADR-B31). 고정 시계로 감사 시각과 바꾼 시각을 함께 움직인다. */
@DisplayName("시각 당시 예산 합계 API")
@Import(MutableClock.Config.class)
class BudgetTotalAsOfTest extends AbstractControllerTest {

  private static final LocalDateTime T0 = LocalDateTime.of(2026, 11, 10, 10, 0);
  private static final DateTimeFormatter OFFSET = DateTimeFormatter.ISO_OFFSET_DATE_TIME;

  @Autowired private MutableClock clock;
  @Autowired private ExpenseService expenseService;
  @Autowired private CategoryService categoryService;
  @Autowired private FamilyService familyService;
  @Autowired private FamilyRepository familyRepository;
  @Autowired private CategoryRepository categoryRepository;
  @Autowired private ExpenseHistoryGuaranteeRepository guaranteeRepository;
  @Autowired private EntityManager entityManager;

  private User user;
  private Family family;
  private Category food;

  @BeforeEach
  void setUp() {
    clock.setTo(T0);
    user = fixtures.getDefaultUser();
    String uuid =
        familyService
            .createFamily(
                user.getUuid(),
                CreateFamilyRequest.builder()
                    .name("리뷰 가족")
                    .monthlyBudget(new BigDecimal("1000000"))
                    .build())
            .getUuid();
    family = familyRepository.findByUuid(CustomUuid.from(uuid)).orElseThrow();
    food = fixtures.categories.category(family).name("식비").build();
    guaranteeRepository.start(T0.minusHours(1));
  }

  @Test
  @DisplayName("만들기, 고치기, 달·카테고리 옮기기, 예산 제외, 카테고리 삭제, 지우기의 앞뒤 시각 합계가 그때의 값이다")
  void totalsFollowHistory() throws Exception {
    Category excluded = fixtures.categories.category(family).name("저축").build();
    excluded.setExcludeFromBudget(true);
    categoryRepository.save(excluded);
    final Category temporary = fixtures.categories.category(family).name("임시").build();

    String a = createAt(1, food, "1000");
    updateAt(
        2,
        a,
        new UpdateExpenseRequest(
            null, new BigDecimal("2000"), null, null, null, null, null, null, null));
    String b = createAt(3, food, "500");
    updateAt(
        4,
        a,
        new UpdateExpenseRequest(
            null, null, null, LocalDateTime.of(2026, 10, 15, 9, 0), null, null, null, null, null));
    updateAt(
        5,
        b,
        new UpdateExpenseRequest(
            excluded.getUuid().getValue(), null, null, null, null, null, null, null, null));
    String c = createAt(6, temporary, "300");
    updateAt(7, c, new UpdateExpenseRequest(null, null, null, null, true, null, null, null, null));
    updateAt(8, c, new UpdateExpenseRequest(null, null, null, null, false, null, null, null, null));
    clock.setTo(T0.plusMinutes(9));
    categoryService.deleteCategory(
        user.getUuid(), family.getUuid(), temporary.getUuid().getValue());
    clock.setTo(T0.plusMinutes(10));
    expenseService.deleteExpense(user.getUuid(), family.getUuid(), CustomUuid.from(c));
    clock.setTo(T0.plusMinutes(11));

    assertTotal(0, "0");
    assertTotal(1, "1000");
    assertTotal(2, "2000");
    assertTotal(3, "2500");
    assertTotal(4, "500");
    assertTotal(5, "0");
    assertTotal(6, "300");
    assertTotal(7, "0");
    assertTotal(8, "300");
    assertTotal(9, "300");
    assertTotal(10, "0");
    assertThat(query("2026-10", at(T0.plusMinutes(10).plusSeconds(30))).get("total").decimalValue())
        .isEqualByComparingTo("2000");
  }

  @Test
  @DisplayName("환급을 적기 전 시각은 결제 금액이고 적은 뒤 시각은 실부담액이다. 환급 뒤 지운 지출의 삭제 전 합계도 실부담액이다")
  void refundCountsOnlyAfterItWasWritten() throws Exception {
    String a = createAt(1, food, "69200");
    updateAt(2, a, UpdateExpenseRequest.builder().refundAmount(new BigDecimal("30000")).build());
    updateAt(3, a, UpdateExpenseRequest.builder().refundAmount(new BigDecimal("49200")).build());
    updateAt(4, a, UpdateExpenseRequest.builder().refundAmount(BigDecimal.ZERO).build());
    updateAt(5, a, UpdateExpenseRequest.builder().refundAmount(new BigDecimal("49200")).build());
    clock.setTo(T0.plusMinutes(6));
    expenseService.deleteExpense(user.getUuid(), family.getUuid(), CustomUuid.from(a));
    clock.setTo(T0.plusMinutes(7));

    assertTotal(1, "69200");
    assertTotal(2, "39200");
    assertTotal(3, "20000");
    assertTotal(4, "69200");
    assertTotal(5, "20000");
    assertTotal(6, "0");
  }

  @Test
  @DisplayName("12월 5일에 11월 지출의 환급을 적으면 12월 1일 시각의 11월 합계는 환급 전, 12월 6일 시각은 환급 뒤 금액이다")
  void refundWrittenNextMonthKeepsEarlierTotal() throws Exception {
    String a = createAt(1, food, "69200");
    clock.setTo(LocalDateTime.of(2026, 12, 5, 9, 0));
    expenseService.updateExpense(
        user.getUuid(),
        family.getUuid(),
        CustomUuid.from(a),
        UpdateExpenseRequest.builder().refundAmount(new BigDecimal("49200")).build());
    clock.setTo(LocalDateTime.of(2026, 12, 7, 9, 0));

    assertThat(
            query("2026-11", at(LocalDateTime.of(2026, 12, 1, 9, 0))).get("total").decimalValue())
        .isEqualByComparingTo("69200");
    assertThat(
            query("2026-11", at(LocalDateTime.of(2026, 12, 6, 9, 0))).get("total").decimalValue())
        .isEqualByComparingTo("20000");
    assertThat(
            query("2026-12", at(LocalDateTime.of(2026, 12, 6, 9, 0))).get("total").decimalValue())
        .isEqualByComparingTo("0");
  }

  @Test
  @DisplayName("at 없이 물으면 지금 시각과 그 달을 돌려주고 합계가 예산 요약과 같다")
  void withoutAtMatchesBudgetSummary() throws Exception {
    createAt(1, food, "12345.67");
    updateAt(
        1,
        createAt(1, food, "69200"),
        UpdateExpenseRequest.builder().refundAmount(new BigDecimal("49200.50")).build());
    fixtures
        .expenses
        .expense(family, food)
        .amount(new BigDecimal("100"))
        .date(LocalDateTime.of(2026, 11, 6, 9, 0))
        .recurringExpenseUuid("r")
        .build();
    clock.setTo(T0.plusMinutes(2));

    JsonNode data = query(null, null);
    assertThat(data.get("month").asText()).isEqualTo("2026-11");
    assertThat(data.get("at").asText()).isEqualTo("2026-11-10T10:02:00+09:00");
    assertThat(data.get("tracked").asBoolean()).isTrue();

    MvcResult summary =
        mockMvc
            .perform(
                get(
                        "/api/v1/families/{familyUuid}/dashboard/budget-summary",
                        family.getUuid().getValue())
                    .param("year", "2026")
                    .param("month", "11"))
            .andExpect(status().isOk())
            .andReturn();
    BigDecimal summarySpent =
        objectMapper
            .readTree(summary.getResponse().getContentAsString())
            .at("/data/total/spent")
            .decimalValue();
    assertThat(data.get("total").decimalValue()).isEqualByComparingTo(summarySpent);
  }

  @Test
  @DisplayName("설명만 고쳐도 이력이 남아 앞 시각을 되짚는다. 이력 없이 수정 시각만 오르면 tracked 가 false 다")
  void descriptionOnlyUpdateStaysTracked() throws Exception {
    String a = createAt(1, food, "1000");
    updateAt(2, a, new UpdateExpenseRequest(null, null, "설명만", null, null, null, null, null, null));
    clock.setTo(T0.plusMinutes(3));
    assertTotal(1, "1000");

    doTransactionWithoutResult(
        () ->
            entityManager
                .createNativeQuery("UPDATE expenses SET updated_at = :later WHERE uuid = :uuid")
                .setParameter("later", T0.plusMinutes(2).plusSeconds(40))
                .setParameter("uuid", a)
                .executeUpdate());

    JsonNode data = query("2026-11", at(T0.plusMinutes(2).plusSeconds(30)));
    assertThat(data.get("tracked").asBoolean()).isFalse();
    assertThat(data.get("total").isNull()).isTrue();
  }

  @Test
  @DisplayName("보장 시작 전이거나 보장 기록이 없으면 tracked 가 false 다")
  void beforeGuaranteeIsUntracked() throws Exception {
    createAt(1, food, "1000");
    clock.setTo(T0.plusMinutes(2));

    JsonNode early = query("2026-11", at(T0.minusHours(2)));
    assertThat(early.get("tracked").asBoolean()).isFalse();
    assertThat(early.get("total").isNull()).isTrue();

    guaranteeRepository.stop();
    JsonNode stopped = query("2026-11", null);
    assertThat(stopped.get("tracked").asBoolean()).isFalse();
    assertThat(stopped.get("total").isNull()).isTrue();
  }

  @Test
  @DisplayName("조회한 뒤 같은 시계 눈금의 쓰기는 조회 시각보다 뒤라 같은 at 의 합계가 그대로다")
  void writeAfterReadInSameTickDoesNotChangeReadTotal() throws Exception {
    String a = createAt(1, food, "100");
    clock.setTo(T0.plusMinutes(2));
    JsonNode first = query("2026-11", null);
    String readAt = first.get("at").asText();
    assertThat(first.get("total").decimalValue()).isEqualByComparingTo("100");

    expenseService.updateExpense(
        user.getUuid(),
        family.getUuid(),
        CustomUuid.from(a),
        new UpdateExpenseRequest(
            null, new BigDecimal("200"), null, null, null, null, null, null, null));

    assertThat(query("2026-11", readAt).get("total").decimalValue()).isEqualByComparingTo("100");
    JsonNode next = query("2026-11", null);
    assertThat(next.get("total").decimalValue()).isEqualByComparingTo("200");
    assertThat(next.get("at").asText()).isNotEqualTo(readAt);
  }

  @Test
  @DisplayName("지역 표기가 붙은 at 은 받고, 오프셋 없는 at, 미래 at, 틀린 month 는 400 이다")
  void validatesInput() throws Exception {
    clock.setTo(T0.plusMinutes(5));
    assertThat(query("2026-11", "2026-11-10T10:01:00+09:00[Asia/Seoul]").get("at").asText())
        .isEqualTo("2026-11-10T10:01:00+09:00");

    perform("2026-11", "2026-11-10T10:01:00").andExpect(status().isBadRequest());
    perform("2026-11", "2026-11-10T11:00:00+09:00").andExpect(status().isBadRequest());
    perform("2026-13", null).andExpect(status().isBadRequest());
    perform("202611", null).andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("month 나 at 이 DB 날짜 범위를 벗어나면 400 과 이유를 돌려주고 경계 안이면 200 이다")
  void rejectsOutOfRangeMonthAndAt() throws Exception {
    perform("0001-01", null).andExpect(status().isOk());
    perform("9999-11", null).andExpect(status().isOk());
    perform(null, "0001-01-01T00:00:00Z").andExpect(status().isOk());

    for (String month : List.of("0000-12", "9999-12", "+999999999-12")) {
      perform(month, null)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.message").value("조회 월은 0001-01부터 9999-11까지여야 합니다"));
    }
    for (String at :
        List.of("-999999999-01-01T00:00:00+18:00", "+999999999-12-31T23:59:59-18:00")) {
      perform(null, at)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.message").value("at 의 연도는 1~9999 사이여야 합니다"));
    }
  }

  @Test
  @DisplayName("가족 구성원이 아니면 403 이다")
  void rejectsNonMember() throws Exception {
    User other = fixtures.users.user().email("other@example.com").build();
    Family otherFamily = fixtures.families.family().owner(other).build();

    mockMvc
        .perform(
            get(
                "/api/v1/families/{familyUuid}/dashboard/budget-total-as-of",
                otherFamily.getUuid().getValue()))
        .andExpect(status().isForbidden());
  }

  private String createAt(int minutes, Category category, String amount) {
    clock.setTo(T0.plusMinutes(minutes));
    return expenseService
        .createExpense(
            user.getUuid(),
            family.getUuid(),
            new CreateExpenseRequest(
                category.getUuid().getValue(),
                new BigDecimal(amount),
                "지출",
                LocalDateTime.of(2026, 11, 5, 12, 0),
                null,
                null,
                null,
                null))
        .getUuid();
  }

  private void updateAt(int minutes, String uuid, UpdateExpenseRequest request) {
    clock.setTo(T0.plusMinutes(minutes));
    expenseService.updateExpense(user.getUuid(), family.getUuid(), CustomUuid.from(uuid), request);
  }

  /** 분 단위 변경 사이의 30초 뒤 시각으로 11월 합계를 확인한다. */
  private void assertTotal(int minutes, String expected) throws Exception {
    JsonNode data = query("2026-11", at(T0.plusMinutes(minutes).plusSeconds(30)));
    assertThat(data.get("tracked").asBoolean()).as("tracked at +%d분", minutes).isTrue();
    assertThat(data.get("total").decimalValue())
        .as("total at +%d분 30초", minutes)
        .isEqualByComparingTo(expected);
  }

  private String at(LocalDateTime local) {
    return local.atZone(MutableClock.ZONE).format(OFFSET);
  }

  private JsonNode query(String month, String at) throws Exception {
    MvcResult result = perform(month, at).andExpect(status().isOk()).andReturn();
    return objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
  }

  private org.springframework.test.web.servlet.ResultActions perform(String month, String at)
      throws Exception {
    MockHttpServletRequestBuilder request =
        get(
            "/api/v1/families/{familyUuid}/dashboard/budget-total-as-of",
            family.getUuid().getValue());
    if (month != null) {
      request.param("month", month);
    }
    if (at != null) {
      request.param("at", at);
    }
    return mockMvc.perform(request).andExpect(jsonPath("$").exists());
  }
}
