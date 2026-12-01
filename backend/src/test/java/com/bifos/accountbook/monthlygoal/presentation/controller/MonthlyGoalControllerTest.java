package com.bifos.accountbook.monthlygoal.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bifos.accountbook.budgetitem.domain.entity.BudgetItem;
import com.bifos.accountbook.budgetitem.domain.repository.BudgetItemRepository;
import com.bifos.accountbook.category.application.service.CategoryService;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.entity.FamilyMember;
import com.bifos.accountbook.family.domain.repository.FamilyMemberRepository;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.monthlygoal.application.dto.ReplaceMonthlyGoalRequest;
import com.bifos.accountbook.monthlygoal.application.service.MonthlyGoalService;
import com.bifos.accountbook.shared.AbstractControllerTest;
import com.bifos.accountbook.shared.MutableClock;
import com.bifos.accountbook.user.domain.entity.User;
import java.math.BigDecimal;
import java.time.LocalDateTime;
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

/** 월 목표 GET·PUT (ADR-B30). 시계는 한국 시간 2026-11-10 이라 이번 달 11월, 다음 달 12월이다. */
@DisplayName("월 목표 API")
@Import(MutableClock.Config.class)
class MonthlyGoalControllerTest extends AbstractControllerTest {

  private static final String URL = "/api/v1/families/{familyUuid}/monthly-goals/{month}";

  @Autowired private MutableClock clock;
  @Autowired private FamilyRepository familyRepository;
  @Autowired private FamilyMemberRepository familyMemberRepository;
  @Autowired private CategoryRepository categoryRepository;
  @Autowired private CategoryService categoryService;
  @Autowired private BudgetItemRepository budgetItemRepository;
  @Autowired private MonthlyGoalService monthlyGoalService;

  private User user;
  private Family family;
  private Category food;
  private Category cafe;

  @BeforeEach
  void setUp() {
    clock.setTo(LocalDateTime.of(2026, 11, 10, 10, 0));
    user = fixtures.getDefaultUser();
    family = fixtures.families.family().budget(new BigDecimal("1000000")).build();
    food = fixtures.categories.category(family).name("외식").build();
    cafe = fixtures.categories.category(family).name("카페").build();
  }

  @Test
  @DisplayName("저장 전에는 버전 0, 저장하면 항목과 확정한 사람, 다시 저장하면 버전이 오른다")
  void readSaveAndReplace() throws Exception {
    mockMvc
        .perform(get(URL, family.getUuid().getValue(), "2026-12"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.month").value("2026-12"))
        .andExpect(jsonPath("$.data.version").value(0))
        .andExpect(jsonPath("$.data.confirmedAt").value(nullValue()))
        .andExpect(jsonPath("$.data.confirmedByName").value(nullValue()))
        .andExpect(jsonPath("$.data.confirmedByMe").value(false))
        .andExpect(jsonPath("$.data.items.length()").value(0));

    save("2026-12", 0, item(food, 200000, "평소 18만원"), item(cafe, 0, "끊기"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.version").value(1))
        .andExpect(jsonPath("$.data.confirmedAt").value("2026-11-10T10:00:00+09:00"))
        .andExpect(jsonPath("$.data.confirmedByName").value(user.getName()))
        .andExpect(jsonPath("$.data.confirmedByMe").value(true))
        .andExpect(jsonPath("$.data.items[0].categoryName").value("외식"))
        .andExpect(jsonPath("$.data.items[0].amount").value(200000))
        .andExpect(jsonPath("$.data.items[0].reason").value("평소 18만원"))
        .andExpect(jsonPath("$.data.items[1].amount").value(0));

    save("2026-12", 1, item(food, 150000, "기존 200,000원에서 변경"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.version").value(2))
        .andExpect(jsonPath("$.data.items.length()").value(1))
        .andExpect(jsonPath("$.data.items[0].amount").value(150000));

    save("2026-12", 2).andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(3));
    mockMvc
        .perform(get(URL, family.getUuid().getValue(), "2026-12"))
        .andExpect(jsonPath("$.data.version").value(3))
        .andExpect(jsonPath("$.data.items.length()").value(0));
  }

  @Test
  @DisplayName("낡은 버전은 409 MG001 이고 data 에 지금 목표가 있으며 아무것도 바뀌지 않는다")
  void staleVersionIsRejected() throws Exception {
    save("2026-11", 0, item(food, 100000, "처음")).andExpect(status().isOk());

    save("2026-11", 0, item(food, 1, "늦은 카드"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("MG001"))
        .andExpect(jsonPath("$.data.version").value(1))
        .andExpect(jsonPath("$.data.items[0].amount").value(100000))
        .andExpect(jsonPath("$.data.confirmedByName").value(user.getName()));

    mockMvc
        .perform(get(URL, family.getUuid().getValue(), "2026-11"))
        .andExpect(jsonPath("$.data.version").value(1))
        .andExpect(jsonPath("$.data.items[0].amount").value(100000));
  }

  @Test
  @DisplayName("지난 달과 다다음 달은 MG002, 예산 제외 카테고리는 MG003 이다")
  void rejectsMonthAndExcludedCategory() throws Exception {
    save("2026-10", 0, item(food, 1000, "지난 달")).andExpect(jsonPath("$.code").value("MG002"));
    save("2027-01", 0, item(food, 1000, "다다음 달")).andExpect(jsonPath("$.code").value("MG002"));

    Category saving = fixtures.categories.category(family).name("저축").build();
    saving.setExcludeFromBudget(true);
    categoryRepository.save(saving);
    save("2026-11", 0, item(saving, 1000, "저축"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("MG003"));
  }

  @Test
  @DisplayName("다른 가족 카테고리, 수입 카테고리, 입력 오류는 400 이나 403 이다")
  void rejectsInvalidItems() throws Exception {
    Family other = fixtures.families.family().name("남의 가족").build();
    Category otherFood = fixtures.categories.category(other).name("외식").build();
    Category salary =
        fixtures.categories.category(family).name("월급").type(CategoryType.INCOME).build();

    save("2026-11", 0, item(otherFood, 1000, "남의 것")).andExpect(status().is4xxClientError());
    save("2026-11", 0, item(salary, 1000, "수입")).andExpect(jsonPath("$.code").value("CT005"));
    save("2026-11", 0, item(food, 1000, "a"), item(food, 2000, "b"))
        .andExpect(status().isBadRequest());
    save("2026-11", 0, item(food, -1, "음수")).andExpect(status().isBadRequest());
    save(
            "2026-11",
            0,
            Map.of("categoryUuid", food.getUuid().getValue(), "amount", 10.5, "reason", "소수"))
        .andExpect(status().isBadRequest());
    save("2026-11", 0, item(food, 1000, "가".repeat(201))).andExpect(status().isBadRequest());
    save("2026-11", 0, item(food, 1000, "두\n줄")).andExpect(status().isBadRequest());
    java.util.ArrayList<Object> withNull = new java.util.ArrayList<>();
    withNull.add(null);
    mockMvc
        .perform(
            put(URL, family.getUuid().getValue(), "2026-11")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of("expectedVersion", 0, "items", withNull))))
        .andExpect(status().isBadRequest());
    save("2026-11", 0, item(food, 1000, "가".repeat(200))).andExpect(status().isOk());
  }

  @Test
  @DisplayName("지운 카테고리와 예산 제외로 바뀐 카테고리의 기존 항목은 그대로면 보존되고 값을 바꾸면 거절된다")
  void preservesUntouchedItemsOfDeletedOrExcludedCategories() throws Exception {
    final Category defaultCategory = defaultCategory();
    save("2026-11", 0, item(food, 100000, "외식"), item(cafe, 30000, "카페"))
        .andExpect(status().isOk());
    categoryService.deleteCategory(user.getUuid(), family.getUuid(), cafe.getUuid().getValue());
    Category reloadedFood = categoryRepository.findByUuid(food.getUuid()).orElseThrow();
    reloadedFood.setExcludeFromBudget(true);
    categoryRepository.save(reloadedFood);

    mockMvc
        .perform(get(URL, family.getUuid().getValue(), "2026-11"))
        .andExpect(jsonPath("$.data.items[1].categoryName").value(nullValue()));

    save(
            "2026-11",
            1,
            item(food, 100000, "외식"),
            item(cafe, 30000, "카페"),
            item(defaultCategory, 5000, "기타"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.items.length()").value(3));
    save("2026-11", 2, item(food, 90000, "외식"), item(cafe, 30000, "카페"))
        .andExpect(jsonPath("$.code").value("MG003"));
    save("2026-11", 2, item(food, 100000, "외식"), item(cafe, 20000, "카페"))
        .andExpect(status().isNotFound());
  }

  @Test
  @DisplayName("구성원이 아니거나 탈퇴한 사람은 403 이고, 저장 앞뒤로 예산과 예산 항목 한도가 같다")
  void accessAndBudgetUntouched() throws Exception {
    BudgetItem budgetItem =
        budgetItemRepository.save(
            BudgetItem.builder()
                .familyUuid(family.getUuid())
                .name("외식")
                .monthlyLimit(new BigDecimal("300000"))
                .build());
    save("2026-11", 0, item(food, 100000, "외식")).andExpect(status().isOk());
    assertThat(familyRepository.findByUuid(family.getUuid()).orElseThrow().getMonthlyBudget())
        .isEqualByComparingTo("1000000");
    assertThat(
            budgetItemRepository
                .findActiveByUuidAndFamilyUuid(budgetItem.getUuid(), family.getUuid())
                .orElseThrow()
                .getMonthlyLimit())
        .isEqualByComparingTo("300000");

    User stranger = fixtures.users.user().email("stranger@example.com").build();
    Family strangers = fixtures.families.family().name("남").owner(stranger).build();
    mockMvc
        .perform(get(URL, strangers.getUuid().getValue(), "2026-11"))
        .andExpect(status().isForbidden());

    FamilyMember me =
        familyMemberRepository
            .findByFamilyUuidAndUserUuid(family.getUuid(), user.getUuid())
            .orElseThrow();
    me.leave();
    familyMemberRepository.save(me);
    save("2026-11", 1, item(food, 1, "탈퇴 뒤")).andExpect(status().isForbidden());
  }

  @Test
  @DisplayName("구성원이 아니면 낡은 버전으로 보내도 409 가 아니라 403 이고 다른 가족의 목표를 받지 못한다")
  void nonMemberDoesNotReceiveConflictData() throws Exception {
    User stranger = fixtures.users.user().email("owner2@example.com").build();
    Family strangers = fixtures.families.family().name("남").owner(stranger).build();
    Category theirs = fixtures.categories.category(strangers).name("비밀").build();
    monthlyGoalService.replaceMonthlyGoal(
        stranger.getUuid(),
        strangers.getUuid(),
        java.time.YearMonth.of(2026, 11),
        new ReplaceMonthlyGoalRequest(
            0,
            List.of(
                new ReplaceMonthlyGoalRequest.Item(
                    theirs.getUuid().getValue(), new BigDecimal("777000"), "남의 목표"))));

    mockMvc
        .perform(
            put(URL, strangers.getUuid().getValue(), "2026-11")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    objectMapper.writeValueAsString(
                        Map.of("expectedVersion", 0, "items", List.of()))))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.not("MG001")))
        .andExpect(jsonPath("$.data").doesNotExist());
  }

  private Category defaultCategory() {
    Category category =
        Category.builder()
            .familyUuid(family.getUuid())
            .name("미분류")
            .type(CategoryType.EXPENSE)
            .isDefault(true)
            .build();
    return categoryRepository.save(category);
  }

  private static Map<String, Object> item(Category category, long amount, String reason) {
    Map<String, Object> item = new LinkedHashMap<>();
    item.put("categoryUuid", category.getUuid().getValue());
    item.put("amount", amount);
    item.put("reason", reason);
    return item;
  }

  @SafeVarargs
  private ResultActions save(String month, int expectedVersion, Map<String, Object>... items)
      throws Exception {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("expectedVersion", expectedVersion);
    body.put("items", List.of(items));
    return mockMvc.perform(
        put(URL, family.getUuid().getValue(), month)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(body)));
  }
}
