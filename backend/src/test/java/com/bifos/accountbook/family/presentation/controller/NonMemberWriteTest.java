package com.bifos.accountbook.family.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.shared.AbstractControllerTest;
import com.bifos.accountbook.user.domain.entity.User;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 구성원이 아닌 가족에 저장하는 요청을 막는지 확인한다.
 *
 * <p>지출 등록과 고정 지출 수정은 {@code ApiTokenAuthenticationFilterTest}, 고정 지출 등록은 {@code
 * RecurringExpenseControllerTest}, 고정 수입 수정은 {@code RecurringIncomeControllerTest} 가 확인한다.
 */
@DisplayName("구성원이 아닌 가족의 등록과 수정 통합 테스트")
class NonMemberWriteTest extends AbstractControllerTest {

  /** 남의 가족에 보내는 쓰기 요청. 수정은 그 가족에 이미 있는 기록을 고친다. */
  private enum Write {
    EXPENSE_UPDATE(HttpMethod.PUT, "expenses"),
    INCOME_CREATE(HttpMethod.POST, "incomes"),
    INCOME_UPDATE(HttpMethod.PUT, "incomes"),
    CATEGORY_CREATE(HttpMethod.POST, "categories"),
    CATEGORY_UPDATE(HttpMethod.PUT, "categories"),
    BUDGET_ITEM_CREATE(HttpMethod.POST, "budget-items"),
    BUDGET_ITEM_UPDATE(HttpMethod.PUT, "budget-items"),
    RECURRING_INCOME_CREATE(HttpMethod.POST, "recurring-incomes");

    private final HttpMethod method;
    private final String resource;

    Write(HttpMethod method, String resource) {
      this.method = method;
      this.resource = resource;
    }

    private String table() {
      return resource.replace('-', '_');
    }
  }

  @Autowired private JdbcTemplate jdbcTemplate;

  private Family family;
  private Category food;
  private Category snack;
  private Category salary;
  private User outsider;

  @BeforeEach
  void setUp() throws Exception {
    fixtures.getDefaultUser();
    family = fixtures.getDefaultFamily();
    food = fixtures.categories.category(family).name("식비").build();
    snack = fixtures.categories.category(family).name("간식").build();
    salary = fixtures.categories.category(family).name("급여").type(CategoryType.INCOME).build();
    fixtures.expenses.expense(family, food).build();
    fixtures.incomes.income(family, salary).build();
    send(HttpMethod.POST, "budget-items", body(Write.BUDGET_ITEM_UPDATE, "생활비"))
        .andExpect(status().isCreated());

    outsider = fixtures.users.getOtherUser();
    fixtures.families.family().owner(outsider).build();
  }

  @ParameterizedTest(name = "{0}")
  @EnumSource
  @DisplayName("구성원이 아니면 403 F003 이고 기록이 그대로다")
  void nonMemberIsRejected(Write write) throws Exception {
    String path = write.method == HttpMethod.PUT ? existingPath(write) : write.resource;
    List<Map<String, Object>> before = rows(write);
    fixtures.users.setSecurityContext(outsider);

    send(write.method, path, body(write, "바뀐 이름"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("F003"));

    assertThat(rows(write)).isEqualTo(before);
  }

  @ParameterizedTest(name = "{0}")
  @EnumSource
  @DisplayName("같은 요청을 구성원이 보내면 저장한다")
  void memberIsAccepted(Write write) throws Exception {
    String path = write.method == HttpMethod.PUT ? existingPath(write) : write.resource;
    List<Map<String, Object>> before = rows(write);

    send(write.method, path, body(write, "바뀐 이름")).andExpect(status().is2xxSuccessful());

    assertThat(rows(write)).isNotEqualTo(before);
  }

  private String existingPath(Write write) {
    String uuid =
        jdbcTemplate.queryForObject(
            "SELECT uuid FROM " + write.table() + " WHERE family_uuid = ? ORDER BY id LIMIT 1",
            String.class,
            family.getUuid().getValue());
    return write.resource + "/" + uuid;
  }

  private List<Map<String, Object>> rows(Write write) {
    return jdbcTemplate.queryForList("SELECT * FROM " + write.table() + " ORDER BY id");
  }

  private Map<String, Object> body(Write write, String name) {
    return switch (write) {
      case EXPENSE_UPDATE -> Map.of("amount", 77000, "description", name);
      case INCOME_CREATE, INCOME_UPDATE ->
          Map.of("categoryUuid", uuid(salary), "amount", 77000, "description", name);
      case CATEGORY_CREATE -> Map.of("name", name, "type", "EXPENSE");
      case CATEGORY_UPDATE -> Map.of("name", name);
      // 카테고리는 한 예산 항목에만 속한다. 식비는 이미 있는 항목이 쓴다
      case BUDGET_ITEM_CREATE ->
          Map.of("name", name, "monthlyLimit", 77000, "categoryUuids", List.of(uuid(snack)));
      case BUDGET_ITEM_UPDATE ->
          Map.of("name", name, "monthlyLimit", 77000, "categoryUuids", List.of(uuid(food)));
      case RECURRING_INCOME_CREATE ->
          Map.of(
              "name",
              name,
              "categoryUuid",
              uuid(salary),
              "amount",
              77000,
              "schedule",
              Map.of("kind", "LAST_DAY"));
    };
  }

  private static String uuid(Category category) {
    return category.getUuid().getValue();
  }

  private ResultActions send(HttpMethod method, String path, Map<String, Object> body)
      throws Exception {
    return mockMvc.perform(
        request(method, "/api/v1/families/" + family.getUuid().getValue() + "/" + path)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(body)));
  }
}
