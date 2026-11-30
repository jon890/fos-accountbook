package com.bifos.accountbook.recurring.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.entity.FamilyMember;
import com.bifos.accountbook.family.domain.repository.FamilyMemberRepository;
import com.bifos.accountbook.recurring.domain.entity.RecurringIncomeRun;
import com.bifos.accountbook.recurring.domain.repository.RecurringIncomeRepository;
import com.bifos.accountbook.recurring.domain.repository.RecurringIncomeRunRepository;
import com.bifos.accountbook.shared.AbstractControllerTest;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

@DisplayName("반복 수입 API 통합 테스트")
class RecurringIncomeControllerTest extends AbstractControllerTest {

  private static final String BASE = "/api/v1/families/{familyUuid}/recurring-incomes";

  @Autowired private RecurringIncomeRepository repository;
  @Autowired private RecurringIncomeRunRepository runRepository;
  @Autowired private FamilyMemberRepository familyMemberRepository;

  private User owner;
  private Family family;
  private Category salary;

  @BeforeEach
  void setUp() {
    owner = fixtures.getDefaultUser();
    family = fixtures.families.family().owner(owner).build();
    salary = fixtures.categories.category(family).name("급여").type(CategoryType.INCOME).build();
  }

  @Test
  @DisplayName("말일 설정을 등록하면 201 과 일정·처리 여부를 돌려준다")
  void createsLastDaySetting() throws Exception {
    create(body("월급", "3000000", salary, Map.of("kind", "LAST_DAY")))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.name").value("월급"))
        .andExpect(jsonPath("$.data.amount").value(3000000))
        .andExpect(jsonPath("$.data.categoryUuid").value(salary.getUuid().getValue()))
        .andExpect(jsonPath("$.data.category.name").value("급여"))
        .andExpect(jsonPath("$.data.schedule.kind").value("LAST_DAY"))
        .andExpect(jsonPath("$.data.schedule.dayOfMonth").value(nullValue()))
        .andExpect(jsonPath("$.data.processedForMonth").value(false));
  }

  @Test
  @DisplayName("31일 설정을 등록할 수 있다")
  void createsDay31Setting() throws Exception {
    create(body("월세", "500000", salary, schedule(31)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.schedule.kind").value("DAY_OF_MONTH"))
        .andExpect(jsonPath("$.data.schedule.dayOfMonth").value(31));
  }

  @ParameterizedTest(name = "일자 {0} 은 거절한다")
  @ValueSource(ints = {0, 32})
  void rejectsOutOfRangeDay(int day) throws Exception {
    create(body("월급", "1000", salary, schedule(day))).andExpect(status().isBadRequest());
    assertThat(repository.findAllActiveByFamilyUuid(family.getUuid())).isEmpty();
  }

  @Test
  @DisplayName("일자 지정에 일자가 없거나 말일에 일자가 있으면 거절한다")
  void rejectsInconsistentSchedule() throws Exception {
    create(body("월급", "1000", salary, Map.of("kind", "DAY_OF_MONTH")))
        .andExpect(status().isBadRequest());
    create(body("월급", "1000", salary, Map.of("kind", "LAST_DAY", "dayOfMonth", 25)))
        .andExpect(status().isBadRequest());
    assertThat(repository.findAllActiveByFamilyUuid(family.getUuid())).isEmpty();
  }

  @Test
  @DisplayName("지출 카테고리와 다른 가족 카테고리는 거절한다")
  void rejectsExpenseAndOtherFamilyCategories() throws Exception {
    Category expense = fixtures.categories.category(family).name("식비").build();
    User other = fixtures.users.getOtherUser();
    Family otherFamily = fixtures.families.family().owner(other).build();
    Category otherSalary =
        fixtures.categories.category(otherFamily).name("급여").type(CategoryType.INCOME).build();

    create(body("월급", "1000", expense, schedule(25))).andExpect(status().isBadRequest());
    create(body("월급", "1000", otherSalary, schedule(25))).andExpect(status().is4xxClientError());

    String uuid = createdUuid(body("월급", "1000", salary, schedule(25)));
    update(uuid, Map.of("categoryUuid", expense.getUuid().getValue()))
        .andExpect(status().isBadRequest());
    assertThat(stored(uuid).getCategoryUuid()).isEqualTo(salary.getUuid());
  }

  @Test
  @DisplayName("MockMvc 요청 뒤 테스트 사용자를 바꾸면 다음 요청에 새 사용자가 적용된다")
  void switchesFixtureUserAfterMockMvcRequest() throws Exception {
    list(null).andExpect(status().isOk());

    fixtures.users.setSecurityContext(fixtures.users.getOtherUser());
    list(null).andExpect(status().isForbidden());

    fixtures.users.setSecurityContext(owner);
    list(null).andExpect(status().isOk());
  }

  @Test
  @DisplayName("같은 가족 활성 구성원은 수정·종료하고 다른 가족과 탈퇴 구성원은 거절한다")
  void sharesManagementWithinFamilyOnly() throws Exception {
    final String uuid = createdUuid(body("월급", "1000", salary, schedule(25)));
    User member = fixtures.users.getOtherUser();
    final FamilyMember membership =
        familyMemberRepository.save(
            FamilyMember.builder().familyUuid(family.getUuid()).userUuid(member.getUuid()).build());
    User outsider = fixtures.users.getOtherUser();
    fixtures.families.family().owner(outsider).build();

    fixtures.users.setSecurityContext(outsider);
    list(null).andExpect(status().isForbidden());
    update(uuid, Map.of("amount", 2000)).andExpect(status().isForbidden());
    end(uuid).andExpect(status().isForbidden());

    fixtures.users.setSecurityContext(member);
    update(uuid, Map.of("amount", 2000))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.amount").value(2000));

    membership.leave();
    familyMemberRepository.save(membership);
    list(null).andExpect(status().isForbidden());
    end(uuid).andExpect(status().isForbidden());

    fixtures.users.setSecurityContext(owner);
    end(uuid).andExpect(status().isOk());
    list(null).andExpect(jsonPath("$.data.items.length()").value(0));
  }

  @Test
  @DisplayName("목록은 요청 월의 처리 이력이 있는 설정만 처리됨으로 표시한다")
  void listsProcessedForRequestedMonth() throws Exception {
    String processed = createdUuid(body("월급", "1000", salary, schedule(25)));
    createdUuid(body("월세", "500", salary, Map.of("kind", "LAST_DAY")));
    YearMonth april = YearMonth.of(2026, 4);
    runRepository.save(new RecurringIncomeRun(stored(processed), april, LocalDate.of(2026, 4, 25)));

    list("2026-04")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(2))
        .andExpect(jsonPath("$.data.items[0].name").value("월급"))
        .andExpect(jsonPath("$.data.items[0].processedForMonth").value(true))
        .andExpect(jsonPath("$.data.items[1].processedForMonth").value(false));
    list("2026-05").andExpect(jsonPath("$.data.items[0].processedForMonth").value(false));
    list("2026-4").andExpect(status().isBadRequest());
    list("april").andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("금액만 수정하면 적용 시작일을 유지하고 일정이 바뀌면 다시 잡는다")
  void keepsEffectiveDateUnlessScheduleChanges() throws Exception {
    String uuid = createdUuid(body("월급", "1000", salary, schedule(25)));
    LocalDate effectiveFrom = stored(uuid).getEffectiveFrom();

    update(uuid, Map.of("amount", 1500, "schedule", schedule(25))).andExpect(status().isOk());
    assertThat(stored(uuid).getEffectiveFrom()).isEqualTo(effectiveFrom);
    assertThat(stored(uuid).getAmount()).isEqualByComparingTo("1500");

    update(uuid, Map.of("schedule", Map.of("kind", "LAST_DAY")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.schedule.kind").value("LAST_DAY"));
    assertThat(stored(uuid).getDayOfMonth()).isZero();
  }

  @Test
  @DisplayName("다른 가족 경로로 설정을 수정하면 찾을 수 없다")
  void rejectsOtherFamilyPath() throws Exception {
    String uuid = createdUuid(body("월급", "1000", salary, schedule(25)));
    Family ownerSecondFamily = fixtures.families.family().owner(owner).build();

    mockMvc
        .perform(
            put(BASE + "/{uuid}", ownerSecondFamily.getUuid().getValue(), uuid)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("amount", 1))))
        .andExpect(status().isNotFound());
    assertThat(stored(uuid).getAmount()).isEqualByComparingTo("1000");
  }

  private Map<String, Object> body(
      String name, String amount, Category category, Map<String, Object> schedule) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("name", name);
    body.put("amount", new java.math.BigDecimal(amount));
    body.put("categoryUuid", category.getUuid().getValue());
    body.put("schedule", schedule);
    return body;
  }

  private static Map<String, Object> schedule(int day) {
    return Map.of("kind", "DAY_OF_MONTH", "dayOfMonth", day);
  }

  private ResultActions create(Map<String, Object> body) throws Exception {
    return mockMvc.perform(
        post(BASE, family.getUuid().getValue())
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(body)));
  }

  private String createdUuid(Map<String, Object> body) throws Exception {
    String json =
        create(body).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    JsonNode node = objectMapper.readTree(json);
    return node.path("data").path("uuid").asText();
  }

  private ResultActions update(String uuid, Map<String, Object> body) throws Exception {
    return mockMvc.perform(
        put(BASE + "/{uuid}", family.getUuid().getValue(), uuid)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(body)));
  }

  private ResultActions end(String uuid) throws Exception {
    return mockMvc.perform(delete(BASE + "/{uuid}", family.getUuid().getValue(), uuid));
  }

  private ResultActions list(String month) throws Exception {
    var request = get(BASE, family.getUuid().getValue());
    if (month != null) {
      request = request.param("month", month);
    }
    return mockMvc.perform(request);
  }

  private com.bifos.accountbook.recurring.domain.entity.RecurringIncome stored(String uuid) {
    return repository
        .findActiveByFamilyUuidAndUuid(family.getUuid(), CustomUuid.from(uuid))
        .orElseThrow();
  }
}
