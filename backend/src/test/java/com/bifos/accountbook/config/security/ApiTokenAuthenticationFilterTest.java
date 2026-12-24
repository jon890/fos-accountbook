package com.bifos.accountbook.config.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bifos.accountbook.apitoken.application.dto.CreateApiTokenRequest;
import com.bifos.accountbook.apitoken.application.dto.CreatedApiTokenResponse;
import com.bifos.accountbook.apitoken.application.service.ApiTokenService;
import com.bifos.accountbook.apitoken.domain.entity.ApiToken;
import com.bifos.accountbook.apitoken.infra.repository.jpa.ApiTokenJpaRepository;
import com.bifos.accountbook.budgetitem.application.dto.BudgetItemRequest;
import com.bifos.accountbook.budgetitem.application.dto.BudgetItemResponse;
import com.bifos.accountbook.budgetitem.application.service.BudgetItemService;
import com.bifos.accountbook.category.application.service.CategoryService;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.expense.application.dto.CreateExpenseRequest;
import com.bifos.accountbook.expense.application.dto.UpdateExpenseRequest;
import com.bifos.accountbook.expense.domain.entity.Expense;
import com.bifos.accountbook.expense.infra.repository.jpa.ExpenseJpaRepository;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.infra.repository.jpa.FamilyJpaRepository;
import com.bifos.accountbook.recurring.domain.entity.RecurringExpense;
import com.bifos.accountbook.recurring.domain.repository.RecurringExpenseRepository;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseSchedule;
import com.bifos.accountbook.recurring.presentation.dto.ConfirmRecurringExpenseRequest;
import com.bifos.accountbook.recurring.presentation.dto.CreateRecurringExpenseRequest;
import com.bifos.accountbook.recurring.presentation.dto.UpdateRecurringExpenseRequest;
import com.bifos.accountbook.shared.AbstractControllerTest;
import com.bifos.accountbook.shared.utils.BusinessTime;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import com.bifos.accountbook.user.domain.value.UserStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@DisplayName("연동 토큰 인증 필터 통합 테스트")
class ApiTokenAuthenticationFilterTest extends AbstractControllerTest {

  @Autowired private ApiTokenService apiTokenService;

  @Autowired private CategoryService categoryService;

  @Autowired private BudgetItemService budgetItemService;

  @Autowired private ApiTokenJpaRepository apiTokenJpaRepository;

  @Autowired private ExpenseJpaRepository expenseJpaRepository;

  @Autowired private FamilyJpaRepository familyJpaRepository;

  @Autowired private RecurringExpenseRepository recurringExpenseRepository;

  @Autowired private JwtTokenProvider jwtTokenProvider;

  @Autowired private JdbcTemplate jdbcTemplate;

  private User userA;
  private Family familyA;
  private Category categoryA;
  private CreatedApiTokenResponse tokenA;

  @BeforeEach
  void setUp() {
    userA = fixtures.users.user().email("token-owner@test.com").build();
    familyA = fixtures.families.family().owner(userA).build();
    categoryA = fixtures.categories.category(familyA).build();
    tokenA = apiTokenService.issue(userA.getUuid(), new CreateApiTokenRequest("가계부 봇"));
  }

  private ResultActions perform(MockHttpServletRequestBuilder request, String rawToken)
      throws Exception {
    SecurityContextHolder.clearContext();
    return mockMvc.perform(request.header("Authorization", "Bearer " + rawToken));
  }

  private String expensesUrl(Family family) {
    return "/api/v1/families/" + family.getUuid().getValue() + "/expenses";
  }

  private String recurringExpensesUrl(Family family) {
    return "/api/v1/families/" + family.getUuid().getValue() + "/recurring-expenses";
  }

  private String recurringIncomesUrl(Family family) {
    return "/api/v1/families/" + family.getUuid().getValue() + "/recurring-incomes";
  }

  private String createRecurringIncomeBody(Family family) throws Exception {
    Category salary =
        fixtures.categories.category(family).name("예시 급여").type(CategoryType.INCOME).build();
    return """
        {"name":"예시 월급","amount":1000.25,"categoryUuid":"%s","schedule":{"kind":"LAST_DAY"}}
        """
        .formatted(salary.getUuid().getValue());
  }

  private String updateRecurringExpenseBody(String name, String amount) throws Exception {
    return objectMapper.writeValueAsString(
        new UpdateRecurringExpenseRequest(
            null, name, new BigDecimal(amount), null, null, null, null));
  }

  private String createExpenseBody(Category category, String amount) throws Exception {
    return objectMapper.writeValueAsString(
        new CreateExpenseRequest(
            category.getUuid().getValue(),
            new BigDecimal(amount),
            "점심",
            null,
            false,
            null,
            null,
            null));
  }

  private ApiToken storedToken() {
    return apiTokenJpaRepository.findAll().stream()
        .filter(token -> token.getUuid().getValue().equals(tokenA.getUuid()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("저장된 토큰이 없다: " + tokenA.getUuid()));
  }

  @Test
  @DisplayName("연동 토큰으로 결제수단을 추가하고 조회하지만 이름 변경과 삭제는 403 A005 다")
  void ownerCanOnlyReadAndAddPaymentMethods() throws Exception {
    String url = "/api/v1/families/" + familyA.getUuid().getValue() + "/payment-methods";
    String body = "{\"name\":\"생활비 카드\"}";
    String created =
        perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body), tokenA.getToken())
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String uuid = objectMapper.readTree(created).at("/data/uuid").asText();

    perform(
            put(url + "/" + uuid)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"다른 이름\"}"),
            tokenA.getToken())
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("A005"));
    perform(delete(url + "/" + uuid), tokenA.getToken())
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("A005"));

    perform(get(url), tokenA.getToken())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[0].uuid").value(uuid))
        .andExpect(jsonPath("$.data[0].name").value("생활비 카드"));
  }

  @Test
  @DisplayName("토큰 주인으로 자기 가족의 지출을 등록, 조회, 수정, 삭제한다")
  void ownerCanManageExpenses() throws Exception {
    String body =
        perform(
                post(expensesUrl(familyA))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(createExpenseBody(categoryA, "12000")),
                tokenA.getToken())
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.amount").value(12000))
            .andExpect(jsonPath("$.data.recurringExpenseUuid").isEmpty())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String expenseUuid = objectMapper.readTree(body).get("data").get("uuid").asText();

    perform(get(expensesUrl(familyA)), tokenA.getToken())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items[*].uuid").value(hasItem(expenseUuid)));

    perform(
            put(expensesUrl(familyA) + "/" + expenseUuid)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new UpdateExpenseRequest(
                            null,
                            new BigDecimal("15000"),
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null))),
            tokenA.getToken())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.amount").value(15000));

    perform(delete(expensesUrl(familyA) + "/" + expenseUuid), tokenA.getToken())
        .andExpect(status().isOk());

    assertThat(expenseJpaRepository.findActiveByUuid(CustomUuid.from(expenseUuid)))
        .as("삭제한 지출은 활성 목록에서 사라져야 한다")
        .isEmpty();
  }

  @Test
  @DisplayName("토큰 주인으로 반복 지출을 조회하고 수정하며, 이미 만든 그 달 지출은 바뀌지 않는다")
  void ownerCanReadAndUpdateRecurringExpenses() throws Exception {
    RecurringExpense template =
        fixtures
            .recurringExpenses
            .recurringExpense(familyA, categoryA)
            .user(userA)
            .name("고정비 A")
            .amount(new BigDecimal("100000"))
            .build();
    String templateUuid = template.getUuid().getValue();
    Expense generated =
        fixtures
            .expenses
            .expense(familyA, categoryA)
            .user(userA)
            .amount(new BigDecimal("100000"))
            .description("고정비 A")
            .recurringExpenseUuid(templateUuid)
            .build();

    perform(get(recurringExpensesUrl(familyA)), tokenA.getToken())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items[*].uuid").value(hasItem(templateUuid)));

    perform(
            put(recurringExpensesUrl(familyA) + "/" + templateUuid)
                .contentType(MediaType.APPLICATION_JSON)
                .content(updateRecurringExpenseBody("고정비 B", "120000")),
            tokenA.getToken())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.name").value("고정비 B"))
        .andExpect(jsonPath("$.data.amount").value(120000));

    assertThat(recurringExpenseRepository.findActiveByUuid(template.getUuid()))
        .as("수정한 템플릿이 저장돼야 한다")
        .hasValueSatisfying(
            saved -> {
              assertThat(saved.getName()).isEqualTo("고정비 B");
              assertThat(saved.getAmount()).isEqualByComparingTo("120000");
            });

    perform(get(expensesUrl(familyA) + "/" + generated.getUuid().getValue()), tokenA.getToken())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.recurringExpenseUuid").value(templateUuid))
        .andExpect(jsonPath("$.data.amount").value(100000))
        .andExpect(jsonPath("$.data.description").value("고정비 A"));

    perform(get(expensesUrl(familyA)), tokenA.getToken())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items[0].recurringExpenseUuid").value(templateUuid));
  }

  @Test
  @DisplayName("토큰 주인이 멤버가 아닌 가족의 반복 지출은 조회도 수정도 403 F003 이다")
  void otherFamilyRecurringExpensesAreRejectedByService() throws Exception {
    User userB = fixtures.users.user().email("other-recurring@test.com").build();
    Family familyB = fixtures.families.family().owner(userB).build();
    Category categoryB = fixtures.categories.category(familyB).build();
    RecurringExpense templateB =
        fixtures
            .recurringExpenses
            .recurringExpense(familyB, categoryB)
            .user(userB)
            .name("고정비 B")
            .amount(new BigDecimal("30000"))
            .build();

    perform(get(recurringExpensesUrl(familyB)), tokenA.getToken())
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("F003"));

    perform(
            put(recurringExpensesUrl(familyB) + "/" + templateB.getUuid().getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .content(updateRecurringExpenseBody("바뀐 이름", "1")),
            tokenA.getToken())
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("F003"));

    perform(
            put(recurringExpensesUrl(familyA) + "/" + templateB.getUuid().getValue())
                .contentType(MediaType.APPLICATION_JSON)
                .content(updateRecurringExpenseBody("바뀐 이름", "1")),
            tokenA.getToken())
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("C005"));

    assertThat(recurringExpenseRepository.findActiveByUuid(templateB.getUuid()))
        .as("다른 가족의 템플릿은 바뀌지 않아야 한다")
        .hasValueSatisfying(saved -> assertThat(saved.getName()).isEqualTo("고정비 B"));
  }

  @Test
  @DisplayName("토큰 주인으로 확인 대기를 기록하고, 멤버가 아닌 가족의 확인은 403 F003 이다")
  void ownerCanConfirmRecurringExpense() throws Exception {
    LocalDate today = LocalDate.now(BusinessTime.ZONE);
    RecurringExpense setting =
        fixtures
            .recurringExpenses
            .recurringExpense(familyA, categoryA)
            .user(userA)
            .schedule(
                RecurringExpenseSchedule.create(
                    today.getDayOfMonth(), null, null, RecurringExpenseRecordMode.CONFIRM),
                today)
            .build();
    String path = "/" + setting.getUuid().getValue() + "/confirm";
    String body =
        objectMapper.writeValueAsString(
            new ConfirmRecurringExpenseRequest(
                YearMonth.from(today).toString(), new BigDecimal("155610"), null));

    Family otherFamily = fixtures.families.family().owner(fixtures.users.user().build()).build();
    perform(
            post(recurringExpensesUrl(otherFamily) + path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body),
            tokenA.getToken())
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("F003"));
    perform(
            post(recurringExpensesUrl(familyA) + path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body),
            tokenA.getToken())
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.amount").value(155610))
        .andExpect(jsonPath("$.data.userUuid").value(userA.getUuid().getValue()));
  }

  @Test
  @DisplayName("연동 토큰으로 반복 지출을 등록하거나 종료하면 403 A005 이다")
  void recurringExpenseCreateAndDeleteAreForbidden() throws Exception {
    RecurringExpense template =
        fixtures.recurringExpenses.recurringExpense(familyA, categoryA).user(userA).build();

    perform(
            post(recurringExpensesUrl(familyA))
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new CreateRecurringExpenseRequest(
                            categoryA.getUuid().getValue(),
                            "고정비 C",
                            new BigDecimal("1000"),
                            1,
                            null,
                            null,
                            null))),
            tokenA.getToken())
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("A005"));

    perform(
            delete(recurringExpensesUrl(familyA) + "/" + template.getUuid().getValue()),
            tokenA.getToken())
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("A005"));

    assertThat(recurringExpenseRepository.findActiveByUuid(template.getUuid()))
        .as("허용 목록 밖 요청으로 템플릿이 종료되면 안 된다")
        .isPresent();
  }

  @Test
  @DisplayName("토큰 주인으로 예산 요약과 예산 항목 목록을 읽고, 예산 항목 쓰기와 단건 조회는 403 A005 이다")
  void ownerCanReadBudgetButNotWriteIt() throws Exception {
    BudgetItemResponse item =
        budgetItemService.createBudgetItem(
            userA.getUuid(),
            familyA.getUuid(),
            new BudgetItemRequest(
                "식비 묶음", new BigDecimal("300000"), List.of(categoryA.getUuid().getValue())));
    String familyUrl = "/api/v1/families/" + familyA.getUuid().getValue();
    String budgetItemsUrl = familyUrl + "/budget-items";

    perform(
            get(familyUrl + "/dashboard/budget-summary").param("year", "2026").param("month", "10"),
            tokenA.getToken())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items[*].budgetItemUuid").value(hasItem(item.getUuid())));

    perform(get(budgetItemsUrl), tokenA.getToken())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data[*].uuid").value(hasItem(item.getUuid())));

    perform(
            post(budgetItemsUrl)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        new BudgetItemRequest(
                            "새 항목",
                            new BigDecimal("1000"),
                            List.of(categoryA.getUuid().getValue())))),
            tokenA.getToken())
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("A005"));

    perform(get(budgetItemsUrl + "/" + item.getUuid()), tokenA.getToken())
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("A005"));

    perform(delete(budgetItemsUrl + "/" + item.getUuid()), tokenA.getToken())
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("A005"));

    perform(get(familyUrl + "/dashboard/stats/monthly"), tokenA.getToken())
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("A005"));

    assertThat(budgetItemService.getBudgetItems(userA.getUuid(), familyA.getUuid()))
        .as("허용 목록 밖 요청으로 예산 항목이 바뀌면 안 된다")
        .extracting(BudgetItemResponse::getUuid)
        .containsExactly(item.getUuid());
  }

  @Test
  @DisplayName("토큰 주인이 멤버가 아닌 가족의 예산은 읽을 수 없고 403 F003 이다")
  void otherFamilyBudgetIsRejectedByService() throws Exception {
    User userB = fixtures.users.user().email("other-budget@test.com").build();
    Family familyB = fixtures.families.family().owner(userB).build();
    String familyUrl = "/api/v1/families/" + familyB.getUuid().getValue();

    perform(
            get(familyUrl + "/dashboard/budget-summary").param("year", "2026").param("month", "10"),
            tokenA.getToken())
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("F003"));

    perform(get(familyUrl + "/budget-items"), tokenA.getToken())
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("F003"));
  }

  @Test
  @DisplayName("토큰 주인이 멤버가 아닌 가족에 지출을 등록하면 403 F003 이다")
  void otherFamilyIsRejectedByService() throws Exception {
    User userB = fixtures.users.user().email("other-family@test.com").build();
    Family familyB = fixtures.families.family().owner(userB).build();
    Category categoryB = fixtures.categories.category(familyB).build();

    perform(
            post(expensesUrl(familyB))
                .contentType(MediaType.APPLICATION_JSON)
                .content(createExpenseBody(categoryB, "5000")),
            tokenA.getToken())
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("F003"));
  }

  @Test
  @DisplayName("허용 목록 밖의 경로는 403 A005 이고 가족은 삭제되지 않는다")
  void pathsOutsideAllowListAreForbidden() throws Exception {
    perform(get("/api/v1/users/me/api-tokens"), tokenA.getToken())
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("A005"))
        .andExpect(jsonPath("$.path").value("/api/v1/users/me/api-tokens"))
        .andExpect(header().doesNotExist("WWW-Authenticate"));

    perform(delete("/api/v1/families/" + familyA.getUuid().getValue()), tokenA.getToken())
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("A005"));

    assertThat(familyJpaRepository.findActiveByUuid(familyA.getUuid()))
        .as("허용 목록 밖 요청으로 가족이 삭제되면 안 된다")
        .isPresent();
  }

  @Test
  @DisplayName("연동 토큰으로 카드 거래를 미리 보고 등록하면 토큰 주인이 만든 지출이 저장된다")
  void previewsAndRegistersCardTransactions() throws Exception {
    categoryService.createDefaultCategoriesForFamily(familyA.getUuid());
    String url = "/api/v1/families/" + familyA.getUuid().getValue() + "/card-transactions";
    String body =
        """
        {"cardCompany":"lotte","transactions":[{"rowIndex":1,"kind":"purchase","date":"2026-01-05",
        "amount":4500,"merchant":"예시카페","categoryUuid":"%s"}]}
        """
            .formatted(categoryA.getUuid().getValue());

    perform(
            post(url + "/preview").contentType(MediaType.APPLICATION_JSON).content(body),
            tokenA.getToken())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.applied").value(false));
    assertThat(expenseJpaRepository.count()).isZero();

    perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body), tokenA.getToken())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.applied").value(true));
    assertThat(expenseJpaRepository.findAll())
        .singleElement()
        .satisfies(expense -> assertThat(expense.getUserUuid()).isEqualTo(userA.getUuid()));
  }

  @Test
  @DisplayName("폐기한 토큰으로 부르면 401 A002 이다")
  void revokedTokenIsUnauthorized() throws Exception {
    perform(get("/api/v1/families"), tokenA.getToken()).andExpect(status().isOk());

    apiTokenService.revoke(userA.getUuid(), CustomUuid.from(tokenA.getUuid()));

    perform(get("/api/v1/families"), tokenA.getToken())
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("A002"));
  }

  @Test
  @DisplayName("삭제된 토큰 주인으로 부르면 401 A002 이다")
  void deletedTokenOwnerIsUnauthorized() throws Exception {
    int updatedRows =
        jdbcTemplate.update(
            "UPDATE users SET status = ? WHERE uuid = ?",
            UserStatus.DELETED.getCode(),
            userA.getUuid().getValue());

    assertThat(updatedRows).as("토큰 주인 사용자 상태를 한 행만 변경해야 한다").isEqualTo(1);

    perform(get("/api/v1/families"), tokenA.getToken())
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("A002"));
  }

  @Test
  @DisplayName("발급하지 않은 fab_ 토큰은 401 A002 이고 WWW-Authenticate 로 invalid_token 을 알린다")
  void unknownTokenIsUnauthorized() throws Exception {
    perform(get("/api/v1/families"), "fab_unknown")
        .andExpect(status().isUnauthorized())
        .andExpect(header().string("WWW-Authenticate", "Bearer error=\"invalid_token\""))
        .andExpect(jsonPath("$.code").value("A002"))
        .andExpect(jsonPath("$.success").value(false));
  }

  @Test
  @DisplayName("첫 호출 뒤 마지막 사용 시각이 저장된다")
  void firstCallRecordsLastUsedAt() throws Exception {
    assertThat(storedToken().getLastUsedAt()).as("발급 직후에는 사용 시각이 없다").isNull();

    perform(get("/api/v1/families"), tokenA.getToken()).andExpect(status().isOk());

    assertThat(storedToken().getLastUsedAt()).as("호출 뒤에는 사용 시각이 채워져야 한다").isNotNull();
  }

  @Test
  @DisplayName("JWT 로 부르면 허용 목록과 무관하게 전과 같이 동작한다")
  void jwtStillWorks() throws Exception {
    String jwt = jwtTokenProvider.generateToken(userA).getToken();

    perform(get("/api/v1/users/me/api-tokens"), jwt)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.length()").value(1));
  }

  @Test
  @DisplayName("연동 토큰으로 목록 조회와 수정을 하고 웹 JWT 로 바뀐 설정을 확인한다")
  void integrationTokenListsAndUpdatesRecurringIncome() throws Exception {
    String jwt = jwtTokenProvider.generateToken(userA).getToken();
    String url = recurringIncomesUrl(familyA);
    String createBody = createRecurringIncomeBody(familyA);
    String response =
        perform(post(url).contentType(MediaType.APPLICATION_JSON).content(createBody), jwt)
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String uuid = objectMapper.readTree(response).at("/data/uuid").asText();

    perform(get(url).queryParam("month", "2026-10"), tokenA.getToken())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items[0].uuid").value(uuid))
        .andExpect(jsonPath("$.data.items[0].schedule.kind").value("LAST_DAY"))
        .andExpect(jsonPath("$.data.items[0].processedForMonth").value(false));

    perform(
            put(url + "/" + uuid)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"amount":2000.25,"schedule":{"kind":"DAY_OF_MONTH","dayOfMonth":31}}
                    """),
            tokenA.getToken())
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.amount").value(2000.25));

    perform(
            post(url).contentType(MediaType.APPLICATION_JSON).content(createBody),
            tokenA.getToken())
        .andExpect(status().isForbidden());
    perform(delete(url + "/" + uuid), tokenA.getToken()).andExpect(status().isForbidden());

    perform(get(url), jwt)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(1))
        .andExpect(jsonPath("$.data.items[0].uuid").value(uuid))
        .andExpect(jsonPath("$.data.items[0].name").value("예시 월급"))
        .andExpect(jsonPath("$.data.items[0].amount").value(2000.25))
        .andExpect(jsonPath("$.data.items[0].schedule.dayOfMonth").value(31));
  }

  @Test
  @DisplayName("연동 토큰은 다른 가족 목록과 수정, 다른 가족 설정 UUID 를 거절한다")
  void integrationTokenCannotAccessAnotherFamilysRecurringIncome() throws Exception {
    User other = fixtures.users.user().email("other-recurring-income@test.com").build();
    Family otherFamily = fixtures.families.family().owner(other).build();
    String jwt = jwtTokenProvider.generateToken(other).getToken();
    String url = recurringIncomesUrl(otherFamily);
    String response =
        perform(
                post(url)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(createRecurringIncomeBody(otherFamily)),
                jwt)
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String uuid = objectMapper.readTree(response).at("/data/uuid").asText();
    String update = "{\"amount\":2000.25}";

    perform(get(url), tokenA.getToken()).andExpect(status().isForbidden());
    perform(
            put(url + "/" + uuid).contentType(MediaType.APPLICATION_JSON).content(update),
            tokenA.getToken())
        .andExpect(status().isForbidden());
    perform(
            put(recurringIncomesUrl(familyA) + "/" + uuid)
                .contentType(MediaType.APPLICATION_JSON)
                .content(update),
            tokenA.getToken())
        .andExpect(status().isNotFound());
    perform(get(url), jwt)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items[0].amount").value(1000.25));
  }
}
