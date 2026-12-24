package com.bifos.accountbook.expense.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.expense.domain.repository.ExpenseRevisionRepository;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.paymentmethod.application.dto.PaymentMethodRequest;
import com.bifos.accountbook.paymentmethod.application.service.PaymentMethodService;
import com.bifos.accountbook.shared.AbstractControllerTest;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@DisplayName("지출의 결제수단")
class ExpensePaymentMethodTest extends AbstractControllerTest {

  @Autowired private PaymentMethodService paymentMethodService;
  @Autowired private ExpenseRevisionRepository expenseRevisionRepository;

  private User user;
  private Family family;
  private Category food;
  private String card;
  private String cash;

  @BeforeEach
  void setUp() {
    user = fixtures.getDefaultUser();
    family = fixtures.getDefaultFamily();
    food = fixtures.categories.category(family).name("외식").build();
    card = paymentMethod(user, family, "생활비 카드");
    cash = paymentMethod(user, family, "현금");
  }

  @Test
  @DisplayName("결제수단을 골라 등록하면 등록 응답, 상세, 목록에 UUID 와 이름이 보인다")
  void createWithPaymentMethod() throws Exception {
    create(Map.of("paymentMethodUuid", card))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.paymentMethodUuid").value(card))
        .andExpect(jsonPath("$.data.paymentMethodName").value("생활비 카드"));

    String uuid = list("").at("/items/0/uuid").asText();
    assertPaymentMethod(uuid, card, "생활비 카드");
  }

  @Test
  @DisplayName("결제수단을 고르지 않아도 등록되고 응답의 두 칸은 null 이다")
  void createWithoutPaymentMethod() throws Exception {
    create(Map.of())
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.paymentMethodUuid").value(nullValue()))
        .andExpect(jsonPath("$.data.paymentMethodName").value(nullValue()));
  }

  @Test
  @DisplayName("수정에서 결제수단을 고르고, 보내지 않으면 유지하고, clearPaymentMethod 로 비운다")
  void updateChoosesKeepsAndClears() throws Exception {
    String uuid = created(Map.of());

    update(uuid, Map.of("paymentMethodUuid", card))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.paymentMethodName").value("생활비 카드"));
    update(uuid, Map.of("paymentMethodUuid", cash, "clearPaymentMethod", false))
        .andExpect(status().isOk());
    assertPaymentMethod(uuid, cash, "현금");
    update(uuid, Map.of("description", "메모만")).andExpect(status().isOk());
    assertPaymentMethod(uuid, cash, "현금");

    update(uuid, Map.of("clearPaymentMethod", true))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.paymentMethodUuid").value(nullValue()))
        .andExpect(jsonPath("$.data.paymentMethodName").value(nullValue()));
    assertPaymentMethod(uuid, null, null);
  }

  @Test
  @DisplayName("결제수단을 고르면서 비우라고 보내면 400 이고 지출과 이력이 그대로다")
  void updateRejectsChooseAndClear() throws Exception {
    String uuid = created(Map.of("paymentMethodUuid", card));

    update(uuid, Map.of("paymentMethodUuid", cash, "clearPaymentMethod", true))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("C001"));

    assertPaymentMethod(uuid, card, "생활비 카드");
    assertThat(expenseRevisionRepository.findAllByExpenseUuid(CustomUuid.from(uuid))).isEmpty();
  }

  @Test
  @DisplayName("이름을 바꾸면 지난 지출의 상세와 목록에도 새 이름이 보인다")
  void renameIsShownOnPastExpenses() throws Exception {
    String uuid = created(Map.of("paymentMethodUuid", card));

    paymentMethodService.renamePaymentMethod(
        user.getUuid(), family.getUuid(), CustomUuid.from(card), new PaymentMethodRequest("공용 카드"));

    assertPaymentMethod(uuid, card, "공용 카드");
  }

  @Test
  @DisplayName("삭제한 결제수단이 달린 지출은 메모만 고치거나 같은 UUID 를 다시 보내도 저장되고 결제수단이 그대로다")
  void expenseWithDeletedPaymentMethodStaysEditable() throws Exception {
    String uuid = created(Map.of("paymentMethodUuid", card));
    deletePaymentMethod(card);
    assertPaymentMethod(uuid, card, "생활비 카드");

    update(uuid, Map.of("description", "메모만"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.description").value("메모만"))
        .andExpect(jsonPath("$.data.paymentMethodName").value("생활비 카드"));
    update(uuid, Map.of("description", "같은 값", "paymentMethodUuid", card))
        .andExpect(status().isOk());
    assertPaymentMethod(uuid, card, "생활비 카드");
  }

  @Test
  @DisplayName("삭제한, 없는, 다른 가족의 결제수단은 등록과 다른 지출의 수정에서 404 PM001 이고 지출이 그대로다")
  void rejectsUnavailablePaymentMethod() throws Exception {
    final String uuid = created(Map.of("paymentMethodUuid", cash));
    deletePaymentMethod(card);
    User outsider = fixtures.users.user().email("outsider@example.com").build();
    Family otherFamily = fixtures.families.family().owner(outsider).build();
    String othersCard = paymentMethod(outsider, otherFamily, "남의 카드");

    for (String unavailable : new String[] {card, CustomUuid.generate().getValue(), othersCard}) {
      create(Map.of("paymentMethodUuid", unavailable))
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("PM001"));
      update(uuid, Map.of("description", "바꾸기", "paymentMethodUuid", unavailable))
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("PM001"));
    }

    assertThat(list("").get("totalElements").asInt()).isEqualTo(1);
    assertThat(list("").at("/items/0/description").asText()).isEqualTo("점심");
    assertPaymentMethod(uuid, cash, "현금");
    assertThat(expenseRevisionRepository.findAllByExpenseUuid(CustomUuid.from(uuid))).isEmpty();
  }

  @Test
  @DisplayName("결제수단으로 거르면 그 결제수단으로 낸 지출만 남고 카테고리 조건과 함께 쓸 수 있다")
  void filtersByPaymentMethod() throws Exception {
    Category cafe = fixtures.categories.category(family).name("카페").build();
    final String cardFood = created(Map.of("paymentMethodUuid", card));
    final String cardCafe =
        created(Map.of("paymentMethodUuid", card, "categoryUuid", cafe.getUuid().getValue()));
    created(Map.of("paymentMethodUuid", cash));
    created(Map.of());

    JsonNode byCard = list("paymentMethodId=" + card);
    assertThat(byCard.get("totalElements").asInt()).isEqualTo(2);
    assertThat(byCard.get("items").findValuesAsText("uuid"))
        .containsExactlyInAnyOrder(cardFood, cardCafe);
    assertThat(
            list("paymentMethodId=" + card + "&categoryId=" + cafe.getUuid().getValue())
                .get("items")
                .findValuesAsText("uuid"))
        .containsExactly(cardCafe);
    assertThat(list("paymentMethodId=").get("totalElements").asInt()).isEqualTo(4);
    assertThat(list("").get("totalElements").asInt()).isEqualTo(4);
    mockMvc.perform(get(expensesPath() + "?paymentMethodId=카드")).andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("삭제한 결제수단의 이름을 다시 추가하면 지난 지출이 같은 UUID 로 다시 걸러진다")
  void restoredPaymentMethodFiltersPastExpenses() throws Exception {
    final String uuid = created(Map.of("paymentMethodUuid", card));
    deletePaymentMethod(card);
    assertThat(list("paymentMethodId=" + card).get("totalElements").asInt()).isEqualTo(1);

    String restored = paymentMethod(user, family, "생활비 카드");

    assertThat(restored).isEqualTo(card);
    assertThat(list("paymentMethodId=" + restored).at("/items/0/uuid").asText()).isEqualTo(uuid);
  }

  @Test
  @DisplayName("결제수단만 바꾸거나 비워도 고치기 전 값이 한 줄씩 남는다")
  void paymentMethodOnlyChangeLeavesRevision() throws Exception {
    String uuid = created(Map.of());

    update(uuid, Map.of("paymentMethodUuid", card));
    update(uuid, Map.of("clearPaymentMethod", true));

    assertThat(expenseRevisionRepository.findAllByExpenseUuid(CustomUuid.from(uuid))).hasSize(2);
  }

  /** 상세와 목록이 같은 결제수단을 주는지 본다. */
  private void assertPaymentMethod(String expenseUuid, String uuid, String name) throws Exception {
    JsonNode detail = data(get(expensesPath() + "/" + expenseUuid));
    JsonNode item = list("").at("/items/0");
    for (JsonNode expense : new JsonNode[] {detail, item}) {
      assertThat(expense.get("uuid").asText()).isEqualTo(expenseUuid);
      assertThat(expense.get("paymentMethodUuid").textValue()).isEqualTo(uuid);
      assertThat(expense.get("paymentMethodName").textValue()).isEqualTo(name);
    }
  }

  private String expensesPath() {
    return "/api/v1/families/" + family.getUuid().getValue() + "/expenses";
  }

  private String paymentMethod(User owner, Family ownerFamily, String name) {
    return paymentMethodService
        .addPaymentMethod(owner.getUuid(), ownerFamily.getUuid(), new PaymentMethodRequest(name))
        .getUuid();
  }

  private void deletePaymentMethod(String uuid) {
    paymentMethodService.deletePaymentMethod(
        user.getUuid(), family.getUuid(), CustomUuid.from(uuid));
  }

  private String created(Map<String, Object> fields) throws Exception {
    String body =
        create(fields)
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return objectMapper.readTree(body).at("/data/uuid").asText();
  }

  private ResultActions create(Map<String, Object> fields) throws Exception {
    Map<String, Object> body = new HashMap<>();
    body.put("categoryUuid", food.getUuid().getValue());
    body.put("amount", 5000);
    body.put("description", "점심");
    body.put("date", "2026-11-05T12:00:00");
    body.putAll(fields);
    return send(post(expensesPath()), body);
  }

  private ResultActions update(String uuid, Map<String, Object> fields) throws Exception {
    return send(put(expensesPath() + "/" + uuid), fields);
  }

  private ResultActions send(MockHttpServletRequestBuilder request, Map<String, Object> body)
      throws Exception {
    return mockMvc.perform(
        request
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(body)));
  }

  private JsonNode list(String query) throws Exception {
    return data(get(expensesPath() + "?" + query));
  }

  private JsonNode data(MockHttpServletRequestBuilder request) throws Exception {
    String body =
        mockMvc
            .perform(request)
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return objectMapper.readTree(body).get("data");
  }
}
