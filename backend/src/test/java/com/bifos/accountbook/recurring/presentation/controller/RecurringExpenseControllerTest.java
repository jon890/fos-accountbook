package com.bifos.accountbook.recurring.presentation.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.recurring.presentation.dto.CreateRecurringExpenseRequest;
import com.bifos.accountbook.recurring.presentation.dto.UpdateRecurringExpenseRequest;
import com.bifos.accountbook.shared.AbstractControllerTest;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

@DisplayName("반복 지출 API 통합 테스트")
class RecurringExpenseControllerTest extends AbstractControllerTest {

  private User testUser;
  private Family testFamily;
  private Category testCategory;

  @BeforeEach
  void setUp() {
    doTransactionWithoutResult(
        () -> {
          testUser = fixtures.getDefaultUser();
          testFamily =
              fixtures
                  .families
                  .family()
                  .owner(testUser)
                  .budget(new BigDecimal("1000000.00"))
                  .build();
          testCategory = fixtures.categories.category(testFamily).name("고정비").build();
        });
  }

  @Test
  @DisplayName("반복 지출을 등록할 수 있다")
  void createRecurringExpense_Success() throws Exception {
    CreateRecurringExpenseRequest request =
        new CreateRecurringExpenseRequest(
            testCategory.getUuid().getValue(),
            "넷플릭스",
            new BigDecimal("17000.00"),
            15,
            null,
            null,
            null);

    mockMvc
        .perform(
            post(
                    "/api/v1/families/{familyUuid}/recurring-expenses",
                    testFamily.getUuid().getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-UUID", testUser.getUuid().getValue())
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.success").value(true))
        .andExpect(jsonPath("$.data.uuid").exists())
        .andExpect(jsonPath("$.data.name").value("넷플릭스"))
        .andExpect(jsonPath("$.data.amount").value(17000.00))
        .andExpect(jsonPath("$.data.dayOfMonth").value(15))
        .andExpect(jsonPath("$.data.status").value("ACTIVE"));
  }

  @Test
  @DisplayName("결제일이 32 이상이면 등록에 실패한다")
  void createRecurringExpense_FailsWhenDayOfMonthExceeds31() throws Exception {
    CreateRecurringExpenseRequest request =
        new CreateRecurringExpenseRequest(
            testCategory.getUuid().getValue(),
            "넷플릭스",
            new BigDecimal("17000.00"),
            32,
            null,
            null,
            null);

    mockMvc
        .perform(
            post(
                    "/api/v1/families/{familyUuid}/recurring-expenses",
                    testFamily.getUuid().getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-UUID", testUser.getUuid().getValue())
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("반복 지출 목록을 조회할 수 있다")
  void getRecurringExpenses_Success() throws Exception {
    // Given: 반복 지출 2건 등록
    CreateRecurringExpenseRequest request1 =
        new CreateRecurringExpenseRequest(
            testCategory.getUuid().getValue(),
            "넷플릭스",
            new BigDecimal("17000.00"),
            15,
            null,
            null,
            null);
    CreateRecurringExpenseRequest request2 =
        new CreateRecurringExpenseRequest(
            testCategory.getUuid().getValue(),
            "통신비",
            new BigDecimal("55000.00"),
            25,
            null,
            null,
            null);

    mockMvc
        .perform(
            post(
                    "/api/v1/families/{familyUuid}/recurring-expenses",
                    testFamily.getUuid().getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-UUID", testUser.getUuid().getValue())
                .content(objectMapper.writeValueAsString(request1)))
        .andExpect(status().isCreated());

    mockMvc
        .perform(
            post(
                    "/api/v1/families/{familyUuid}/recurring-expenses",
                    testFamily.getUuid().getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-UUID", testUser.getUuid().getValue())
                .content(objectMapper.writeValueAsString(request2)))
        .andExpect(status().isCreated());

    // When & Then
    mockMvc
        .perform(
            get("/api/v1/families/{familyUuid}/recurring-expenses", testFamily.getUuid().getValue())
                .header("X-User-UUID", testUser.getUuid().getValue()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.success").value(true))
        .andExpect(jsonPath("$.data.totalMonthlyAmount").value(72000.00))
        .andExpect(jsonPath("$.data.items").isArray())
        .andExpect(jsonPath("$.data.items.length()").value(2))
        .andExpect(jsonPath("$.data.items[0].generatedThisMonth").value(false))
        .andExpect(jsonPath("$.data.items[1].generatedThisMonth").value(false));
  }

  @Test
  @DisplayName("반복 지출을 수정할 수 있다")
  void updateRecurringExpense_Success() throws Exception {
    // Given: 반복 지출 등록
    CreateRecurringExpenseRequest createRequest =
        new CreateRecurringExpenseRequest(
            testCategory.getUuid().getValue(),
            "넷플릭스",
            new BigDecimal("17000.00"),
            15,
            null,
            null,
            null);

    String createResponse =
        mockMvc
            .perform(
                post(
                        "/api/v1/families/{familyUuid}/recurring-expenses",
                        testFamily.getUuid().getValue())
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-User-UUID", testUser.getUuid().getValue())
                    .content(objectMapper.writeValueAsString(createRequest)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();

    String uuid = objectMapper.readTree(createResponse).path("data").path("uuid").asText();

    // When: 수정
    UpdateRecurringExpenseRequest updateRequest =
        new UpdateRecurringExpenseRequest(
            null, "넷플릭스 프리미엄", new BigDecimal("23000.00"), 20, null, null, null);

    mockMvc
        .perform(
            put(
                    "/api/v1/families/{familyUuid}/recurring-expenses/{uuid}",
                    testFamily.getUuid().getValue(),
                    uuid)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-UUID", testUser.getUuid().getValue())
                .content(objectMapper.writeValueAsString(updateRequest)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.success").value(true))
        .andExpect(jsonPath("$.data.name").value("넷플릭스 프리미엄"))
        .andExpect(jsonPath("$.data.amount").value(23000.00))
        .andExpect(jsonPath("$.data.dayOfMonth").value(20));

    // Then: 재조회하여 변경값 반영 확인
    mockMvc
        .perform(
            get("/api/v1/families/{familyUuid}/recurring-expenses", testFamily.getUuid().getValue())
                .header("X-User-UUID", testUser.getUuid().getValue()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items[0].name").value("넷플릭스 프리미엄"))
        .andExpect(jsonPath("$.data.items[0].amount").value(23000.00));
  }

  @Test
  @DisplayName("수입 카테고리로 반복 지출을 생성하면 CT005를 반환한다")
  void createRecurringExpense_FailsWhenCategoryTypeIsIncome() throws Exception {
    Category incomeCategory =
        fixtures
            .categories
            .category(testFamily)
            .name("반복 지출 수입 카테고리")
            .type(CategoryType.INCOME)
            .build();
    CreateRecurringExpenseRequest request =
        new CreateRecurringExpenseRequest(
            incomeCategory.getUuid().getValue(),
            "잘못된 반복 지출",
            new BigDecimal("17000.00"),
            15,
            null,
            null,
            null);

    mockMvc
        .perform(
            post(
                    "/api/v1/families/{familyUuid}/recurring-expenses",
                    testFamily.getUuid().getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-UUID", testUser.getUuid().getValue())
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("CT005"));
  }

  @Test
  @DisplayName("수입 카테고리로 반복 지출을 수정하면 CT005를 반환한다")
  void updateRecurringExpense_FailsWhenCategoryTypeIsIncome() throws Exception {
    Category incomeCategory =
        fixtures
            .categories
            .category(testFamily)
            .name("반복 지출 수정용 수입 카테고리")
            .type(CategoryType.INCOME)
            .build();
    CreateRecurringExpenseRequest createRequest =
        new CreateRecurringExpenseRequest(
            testCategory.getUuid().getValue(),
            "수정 대상",
            new BigDecimal("17000.00"),
            15,
            null,
            null,
            null);
    String createResponse =
        mockMvc
            .perform(
                post(
                        "/api/v1/families/{familyUuid}/recurring-expenses",
                        testFamily.getUuid().getValue())
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-User-UUID", testUser.getUuid().getValue())
                    .content(objectMapper.writeValueAsString(createRequest)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String uuid = objectMapper.readTree(createResponse).path("data").path("uuid").asText();
    UpdateRecurringExpenseRequest updateRequest =
        new UpdateRecurringExpenseRequest(
            incomeCategory.getUuid().getValue(), null, null, null, null, null, null);

    mockMvc
        .perform(
            put(
                    "/api/v1/families/{familyUuid}/recurring-expenses/{uuid}",
                    testFamily.getUuid().getValue(),
                    uuid)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-UUID", testUser.getUuid().getValue())
                .content(objectMapper.writeValueAsString(updateRequest)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("CT005"));
  }

  @Test
  @DisplayName("반복 지출을 삭제할 수 있다")
  void deleteRecurringExpense_Success() throws Exception {
    // Given: 반복 지출 등록
    CreateRecurringExpenseRequest createRequest =
        new CreateRecurringExpenseRequest(
            testCategory.getUuid().getValue(),
            "넷플릭스",
            new BigDecimal("17000.00"),
            15,
            null,
            null,
            null);

    String createResponse =
        mockMvc
            .perform(
                post(
                        "/api/v1/families/{familyUuid}/recurring-expenses",
                        testFamily.getUuid().getValue())
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-User-UUID", testUser.getUuid().getValue())
                    .content(objectMapper.writeValueAsString(createRequest)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();

    String uuid = objectMapper.readTree(createResponse).path("data").path("uuid").asText();

    // When: 삭제
    mockMvc
        .perform(
            delete(
                    "/api/v1/families/{familyUuid}/recurring-expenses/{uuid}",
                    testFamily.getUuid().getValue(),
                    uuid)
                .header("X-User-UUID", testUser.getUuid().getValue()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.success").value(true));

    // Then: 재조회 시 목록에서 사라짐 확인
    mockMvc
        .perform(
            get("/api/v1/families/{familyUuid}/recurring-expenses", testFamily.getUuid().getValue())
                .header("X-User-UUID", testUser.getUuid().getValue()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(0));
  }

  @Test
  @DisplayName("존재하지 않는 반복 지출을 수정하면 404를 반환한다")
  void updateRecurringExpense_FailsWhenNotFound() throws Exception {
    String randomUuid = CustomUuid.generate().getValue();

    UpdateRecurringExpenseRequest request =
        new UpdateRecurringExpenseRequest(
            null, "변경된 이름", new BigDecimal("20000.00"), 10, null, null, null);

    mockMvc
        .perform(
            put(
                    "/api/v1/families/{familyUuid}/recurring-expenses/{uuid}",
                    testFamily.getUuid().getValue(),
                    randomUuid)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-UUID", testUser.getUuid().getValue())
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isNotFound());
  }

  @Test
  @DisplayName("존재하지 않는 반복 지출을 삭제하면 404를 반환한다")
  void deleteRecurringExpense_FailsWhenNotFound() throws Exception {
    String randomUuid = CustomUuid.generate().getValue();

    mockMvc
        .perform(
            delete(
                    "/api/v1/families/{familyUuid}/recurring-expenses/{uuid}",
                    testFamily.getUuid().getValue(),
                    randomUuid)
                .header("X-User-UUID", testUser.getUuid().getValue()))
        .andExpect(status().isNotFound());
  }

  @Test
  @DisplayName("결제일이 0이면 등록에 실패한다")
  void createRecurringExpense_FailsWhenDayOfMonthIsZero() throws Exception {
    CreateRecurringExpenseRequest request =
        new CreateRecurringExpenseRequest(
            testCategory.getUuid().getValue(),
            "넷플릭스",
            new BigDecimal("17000.00"),
            0,
            null,
            null,
            null);

    mockMvc
        .perform(
            post(
                    "/api/v1/families/{familyUuid}/recurring-expenses",
                    testFamily.getUuid().getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-UUID", testUser.getUuid().getValue())
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("결제일이 음수이면 등록에 실패한다")
  void createRecurringExpense_FailsWhenDayOfMonthIsNegative() throws Exception {
    CreateRecurringExpenseRequest request =
        new CreateRecurringExpenseRequest(
            testCategory.getUuid().getValue(),
            "넷플릭스",
            new BigDecimal("17000.00"),
            -1,
            null,
            null,
            null);

    mockMvc
        .perform(
            post(
                    "/api/v1/families/{familyUuid}/recurring-expenses",
                    testFamily.getUuid().getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-UUID", testUser.getUuid().getValue())
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("월간 총액 엔드포인트가 반복 지출 합계를 반환한다")
  void getMonthlyTotal_Success() throws Exception {
    // Given: 반복 지출 2건 등록
    CreateRecurringExpenseRequest request1 =
        new CreateRecurringExpenseRequest(
            testCategory.getUuid().getValue(),
            "넷플릭스",
            new BigDecimal("17000.00"),
            15,
            null,
            null,
            null);
    CreateRecurringExpenseRequest request2 =
        new CreateRecurringExpenseRequest(
            testCategory.getUuid().getValue(),
            "통신비",
            new BigDecimal("55000.00"),
            25,
            null,
            null,
            null);

    mockMvc
        .perform(
            post(
                    "/api/v1/families/{familyUuid}/recurring-expenses",
                    testFamily.getUuid().getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-UUID", testUser.getUuid().getValue())
                .content(objectMapper.writeValueAsString(request1)))
        .andExpect(status().isCreated());

    mockMvc
        .perform(
            post(
                    "/api/v1/families/{familyUuid}/recurring-expenses",
                    testFamily.getUuid().getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-UUID", testUser.getUuid().getValue())
                .content(objectMapper.writeValueAsString(request2)))
        .andExpect(status().isCreated());

    // When & Then
    mockMvc
        .perform(
            get(
                    "/api/v1/families/{familyUuid}/recurring-expenses/monthly-total",
                    testFamily.getUuid().getValue())
                .header("X-User-UUID", testUser.getUuid().getValue()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.success").value(true))
        .andExpect(jsonPath("$.data").value(72000.00));
  }

  @Test
  @DisplayName("반복 지출이 없으면 월간 총액이 0이다")
  void getMonthlyTotal_EmptyWhenNoRecurringExpenses() throws Exception {
    mockMvc
        .perform(
            get(
                    "/api/v1/families/{familyUuid}/recurring-expenses/monthly-total",
                    testFamily.getUuid().getValue())
                .header("X-User-UUID", testUser.getUuid().getValue()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.success").value(true))
        .andExpect(jsonPath("$.data").value(0));
  }

  @Test
  @DisplayName("삭제된 반복 지출은 목록에서 제외된다")
  void deletedRecurringExpense_ExcludedFromList() throws Exception {
    // Given: 반복 지출 2건 등록
    CreateRecurringExpenseRequest request1 =
        new CreateRecurringExpenseRequest(
            testCategory.getUuid().getValue(),
            "넷플릭스",
            new BigDecimal("17000.00"),
            15,
            null,
            null,
            null);
    CreateRecurringExpenseRequest request2 =
        new CreateRecurringExpenseRequest(
            testCategory.getUuid().getValue(),
            "통신비",
            new BigDecimal("55000.00"),
            25,
            null,
            null,
            null);

    mockMvc
        .perform(
            post(
                    "/api/v1/families/{familyUuid}/recurring-expenses",
                    testFamily.getUuid().getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-UUID", testUser.getUuid().getValue())
                .content(objectMapper.writeValueAsString(request1)))
        .andExpect(status().isCreated());

    String createResponse =
        mockMvc
            .perform(
                post(
                        "/api/v1/families/{familyUuid}/recurring-expenses",
                        testFamily.getUuid().getValue())
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-User-UUID", testUser.getUuid().getValue())
                    .content(objectMapper.writeValueAsString(request2)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();

    String deletedUuid = objectMapper.readTree(createResponse).path("data").path("uuid").asText();

    // When: 두 번째 항목 삭제
    mockMvc
        .perform(
            delete(
                    "/api/v1/families/{familyUuid}/recurring-expenses/{uuid}",
                    testFamily.getUuid().getValue(),
                    deletedUuid)
                .header("X-User-UUID", testUser.getUuid().getValue()))
        .andExpect(status().isOk());

    // Then: 목록에 1건만 남고 월간 총액도 변경됨
    mockMvc
        .perform(
            get("/api/v1/families/{familyUuid}/recurring-expenses", testFamily.getUuid().getValue())
                .header("X-User-UUID", testUser.getUuid().getValue()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(1))
        .andExpect(jsonPath("$.data.items[0].name").value("넷플릭스"))
        .andExpect(jsonPath("$.data.totalMonthlyAmount").value(17000.00));
  }

  @Test
  @DisplayName("다른 가족의 반복 지출에 접근하면 403을 반환한다")
  void createRecurringExpense_FailsWithForbiddenForOtherFamily() throws Exception {
    // Given: 다른 가족 UUID
    String otherFamilyUuid = CustomUuid.generate().getValue();

    CreateRecurringExpenseRequest request =
        new CreateRecurringExpenseRequest(
            testCategory.getUuid().getValue(),
            "넷플릭스",
            new BigDecimal("17000.00"),
            15,
            null,
            null,
            null);

    // When & Then
    mockMvc
        .perform(
            post("/api/v1/families/{familyUuid}/recurring-expenses", otherFamilyUuid)
                .contentType(MediaType.APPLICATION_JSON)
                .header("X-User-UUID", testUser.getUuid().getValue())
                .content(objectMapper.writeValueAsString(request)))
        .andExpect(status().isForbidden());
  }

  @Test
  @DisplayName("이름이 100자면 등록하고 101자면 400 과 이유를 돌려준다")
  void createRecurringExpense_ValidatesNameLength() throws Exception {
    String path = "/api/v1/families/" + testFamily.getUuid().getValue() + "/recurring-expenses";
    String longest = "가".repeat(100);

    mockMvc
        .perform(
            post(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestNamed(longest))))
        .andExpect(status().isCreated());
    mockMvc
        .perform(
            post(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(requestNamed(longest + "가"))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].field").value("name"))
        .andExpect(jsonPath("$.errors[0].message").value("이름은 100자 이하여야 합니다"));

    mockMvc
        .perform(get(path))
        .andExpect(jsonPath("$.data.items.length()").value(1))
        .andExpect(jsonPath("$.data.items[0].name").value(longest));
  }

  @Test
  @DisplayName("이름을 100자로 수정하면 저장하고 101자면 400 과 이유를 돌려준다")
  void updateRecurringExpense_ValidatesNameLength() throws Exception {
    String path = "/api/v1/families/" + testFamily.getUuid().getValue() + "/recurring-expenses";
    String longest = "가".repeat(100);
    String created =
        mockMvc
            .perform(
                post(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(objectMapper.writeValueAsString(requestNamed("넷플릭스"))))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String uuid = objectMapper.readTree(created).path("data").path("uuid").asText();

    mockMvc
        .perform(
            put(path + "/" + uuid)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new UpdateRecurringExpenseRequest(
                            null, longest, null, null, null, null, null))))
        .andExpect(status().isOk());
    mockMvc
        .perform(
            put(path + "/" + uuid)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new UpdateRecurringExpenseRequest(
                            null, longest + "가", null, null, null, null, null))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].field").value("name"))
        .andExpect(jsonPath("$.errors[0].message").value("이름은 100자 이하여야 합니다"));

    mockMvc.perform(get(path)).andExpect(jsonPath("$.data.items[0].name").value(longest));
  }

  private CreateRecurringExpenseRequest requestNamed(String name) {
    return new CreateRecurringExpenseRequest(
        testCategory.getUuid().getValue(), name, new BigDecimal("17000"), 15, null, null, null);
  }
}
