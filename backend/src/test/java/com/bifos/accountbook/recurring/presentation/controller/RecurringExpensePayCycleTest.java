package com.bifos.accountbook.recurring.presentation.controller;

import static com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode.AUTO;
import static com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode.CONFIRM;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bifos.accountbook.category.application.service.CategoryService;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.entity.FamilyMember;
import com.bifos.accountbook.family.domain.repository.FamilyMemberRepository;
import com.bifos.accountbook.recurring.application.service.RecurringExpenseScheduler;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseSchedule;
import com.bifos.accountbook.shared.AbstractControllerTest;
import com.bifos.accountbook.shared.MutableClock;
import com.bifos.accountbook.user.domain.entity.User;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

@DisplayName("반복 지출 납부 주기와 확인 API 통합 테스트")
@Import(MutableClock.Config.class)
class RecurringExpensePayCycleTest extends AbstractControllerTest {

  private static final String BASE = "/api/v1/families/{familyUuid}/recurring-expenses";
  private static final LocalDate REGISTERED = LocalDate.of(2026, 5, 1);

  @Autowired private MutableClock clock;
  @Autowired private RecurringExpenseScheduler scheduler;
  @Autowired private CategoryService categoryService;
  @Autowired private CategoryRepository categoryRepository;
  @Autowired private FamilyMemberRepository familyMemberRepository;
  @Autowired private JdbcTemplate jdbcTemplate;

  private User owner;
  private Family family;
  private Category tax;

  @BeforeEach
  void setUp() {
    at(REGISTERED);
    owner = fixtures.getDefaultUser();
    family = fixtures.families.family().owner(owner).budget(new BigDecimal("1000000")).build();
    categoryService.createDefaultCategoriesForFamily(family.getUuid());
    tax = fixtures.categories.category(family).name("세금과 공과금").build();
  }

  // ---------- 등록과 수정 ----------

  @Test
  @DisplayName("6월과 12월 말일에 확인하고 기록하는 항목으로 등록하면 그 일정과 이번 달 상태를 돌려준다")
  void createsWithSchedule() throws Exception {
    create(Map.of("lastDay", true, "payMonths", List.of(12, 6), "recordMode", "CONFIRM"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.dayOfMonth").value(31))
        .andExpect(jsonPath("$.data.lastDay").value(true))
        .andExpect(jsonPath("$.data.payMonths", contains(6, 12)))
        .andExpect(jsonPath("$.data.recordMode").value("CONFIRM"))
        .andExpect(jsonPath("$.data.dueDate").value(nullValue()))
        .andExpect(jsonPath("$.data.monthStatus").value("NOT_DUE"));

    assertThat(
            jdbcTemplate.queryForMap(
                "SELECT day_of_month, schedule_day, pay_months, record_mode,"
                    + " CAST(effective_from AS VARCHAR) AS effective_from FROM recurring_expenses"))
        .hasEntrySatisfying("day_of_month", value -> assertThat(value).hasToString("0"))
        .hasEntrySatisfying("schedule_day", value -> assertThat(value).hasToString("0"))
        .hasEntrySatisfying("pay_months", value -> assertThat(value).hasToString("2080"))
        .containsEntry("record_mode", "CONFIRM")
        .containsEntry("effective_from", "2026-05-02");
  }

  @Test
  @DisplayName("새 필드를 보내지 않고 등록하면 매달 자동 기록하는 항목이 된다")
  void createsMonthlyAutoByDefault() throws Exception {
    create(Map.of("dayOfMonth", 15))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.dayOfMonth").value(15))
        .andExpect(jsonPath("$.data.lastDay").value(false))
        .andExpect(jsonPath("$.data.payMonths", contains(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12)))
        .andExpect(jsonPath("$.data.recordMode").value("AUTO"))
        .andExpect(jsonPath("$.data.dueDate").value("2026-05-15"))
        .andExpect(jsonPath("$.data.monthStatus").value("SCHEDULED"));
  }

  @ParameterizedTest(name = "{0}")
  @ValueSource(
      strings = {
        "{}",
        "{\"lastDay\": false}",
        "{\"dayOfMonth\": 31, \"lastDay\": true}",
        "{\"dayOfMonth\": 0}",
        "{\"dayOfMonth\": 32}",
        "{\"dayOfMonth\": 15, \"payMonths\": []}",
        "{\"dayOfMonth\": 15, \"payMonths\": [0]}",
        "{\"dayOfMonth\": 15, \"payMonths\": [13]}",
        "{\"dayOfMonth\": 15, \"payMonths\": [6, 6]}",
        "{\"dayOfMonth\": 15, \"payMonths\": [null]}",
        "{\"dayOfMonth\": 15, \"recordMode\": \"LATER\"}",
      })
  @DisplayName("일정이나 기록 방식이 잘못되면 400 이고 저장하지 않는다")
  void rejectsInvalidSchedule(String schedule) throws Exception {
    create(objectMapper.readValue(schedule, Map.class)).andExpect(status().isBadRequest());

    assertThat(count("SELECT COUNT(*) FROM recurring_expenses")).isZero();
  }

  @Test
  @DisplayName("수정에서 보내지 않은 일정은 유지하고, 날짜만 보내면 말일이 풀린다")
  void updatesOnlySentFields() throws Exception {
    String uuid =
        createdUuid(Map.of("lastDay", true, "payMonths", List.of(6, 12), "recordMode", "CONFIRM"));

    update(uuid, Map.of("name", "새 이름"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.name").value("새 이름"))
        .andExpect(jsonPath("$.data.lastDay").value(true))
        .andExpect(jsonPath("$.data.payMonths", contains(6, 12)))
        .andExpect(jsonPath("$.data.recordMode").value("CONFIRM"));
    update(uuid, Map.of("dayOfMonth", 20))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.lastDay").value(false))
        .andExpect(jsonPath("$.data.dayOfMonth").value(20))
        .andExpect(jsonPath("$.data.payMonths", contains(6, 12)));
  }

  @Test
  @DisplayName("말일 설정에 lastDay false 만 보내거나 말일과 날짜를 함께 보내면 400 이다")
  void rejectsAmbiguousUpdate() throws Exception {
    String uuid = createdUuid(Map.of("lastDay", true));

    update(uuid, Map.of("lastDay", false))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("C001"));
    update(uuid, Map.of("lastDay", true, "dayOfMonth", 31))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("C001"));
    update(uuid, Map.of("payMonths", List.of())).andExpect(status().isBadRequest());

    list(null).andExpect(jsonPath("$.data.items[0].lastDay").value(true));
  }

  @Test
  @DisplayName("일정을 고치면 고치기 전의 확인 대기가 사라지고 다음 예정일부터 적용한다")
  void changingScheduleClearsPending() throws Exception {
    String uuid = createdUuid(Map.of("dayOfMonth", 18, "recordMode", "CONFIRM"));
    at(LocalDate.of(2026, 5, 20));
    list(null).andExpect(jsonPath("$.data.pendingConfirmations.length()").value(1));

    update(uuid, Map.of("dayOfMonth", 15))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.monthStatus").value("NOT_APPLIED"));

    list("2026-06")
        .andExpect(jsonPath("$.data.pendingConfirmations", empty()))
        .andExpect(jsonPath("$.data.items[0].dueDate").value("2026-06-15"))
        .andExpect(jsonPath("$.data.items[0].monthStatus").value("SCHEDULED"));
    confirm(uuid, "2026-05", "150000", null)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("RE004"));
  }

  @Test
  @DisplayName("이름, 금액, 카테고리만 고치거나 같은 일정을 다시 보내면 확인 대기가 남고 새 값으로 보인다")
  void keepsPendingWhenScheduleIsSame() throws Exception {
    Category insurance = fixtures.categories.category(family).name("보험").build();
    String uuid = createdUuid(Map.of("dayOfMonth", 18, "recordMode", "CONFIRM"));
    at(LocalDate.of(2026, 5, 20));

    update(
            uuid,
            Map.of(
                "name",
                "자동차보험",
                "amount",
                200000,
                "categoryUuid",
                insurance.getUuid().getValue(),
                "dayOfMonth",
                18,
                "recordMode",
                "CONFIRM"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.monthStatus").value("PENDING"));

    list(null)
        .andExpect(jsonPath("$.data.pendingConfirmations.length()").value(1))
        .andExpect(jsonPath("$.data.pendingConfirmations[0].recurringExpenseUuid").value(uuid))
        .andExpect(jsonPath("$.data.pendingConfirmations[0].name").value("자동차보험"))
        .andExpect(jsonPath("$.data.pendingConfirmations[0].amount").value(200000))
        .andExpect(jsonPath("$.data.pendingConfirmations[0].category.name").value("보험"))
        .andExpect(jsonPath("$.data.pendingConfirmations[0].yearMonth").value("2026-05"))
        .andExpect(jsonPath("$.data.pendingConfirmations[0].dueDate").value("2026-05-18"));
  }

  // ---------- 목록 ----------

  @Test
  @DisplayName("조회한 달의 상태를 납부 없음, 반영됨, 적용 전, 확인 필요, 예정, 기록 안 됨으로 구분한다")
  void showsMonthStatus() throws Exception {
    setting("다른 달", RecurringExpenseSchedule.create(10, null, List.of(12), AUTO), REGISTERED);
    String recorded = setting("기록함", auto(1), REGISTERED);
    at(LocalDate.of(2026, 6, 1));
    scheduler.generateRecurringExpenses();
    assertThat(expenseCount(recorded)).isEqualTo(1);
    setting("오늘 등록", auto(15), LocalDate.of(2026, 6, 21));
    setting("지난 확인", confirmOn(15), REGISTERED);
    setting("곧 확인", confirmOn(27), REGISTERED);
    setting("아직 이른 확인", confirmOn(28), REGISTERED);
    setting("오늘 자동", auto(20), REGISTERED);
    setting("놓친 자동", auto(19), REGISTERED);

    at(LocalDate.of(2026, 6, 20));
    assertMonthStatus(
        "2026-06",
        Map.of(
            "다른 달", "NOT_DUE",
            "기록함", "RECORDED",
            "오늘 등록", "NOT_APPLIED",
            "지난 확인", "PENDING",
            "곧 확인", "PENDING",
            "아직 이른 확인", "SCHEDULED",
            "오늘 자동", "SCHEDULED",
            "놓친 자동", "MISSED"));
  }

  @Test
  @DisplayName("확인 기한이 지난 달은 기록 안 됨으로, 앞으로 올 달은 예정으로 보인다")
  void showsExpiredAndFutureConfirmation() throws Exception {
    setting("자동차세", confirmOn(15), REGISTERED);
    at(LocalDate.of(2026, 7, 1));

    assertMonthStatus("2026-04", Map.of("자동차세", "NOT_APPLIED"));
    assertMonthStatus("2026-05", Map.of("자동차세", "MISSED"));
    assertMonthStatus("2026-06", Map.of("자동차세", "PENDING"));
    assertMonthStatus("2026-07", Map.of("자동차세", "SCHEDULED"));
    assertMonthStatus("2027-07", Map.of("자동차세", "SCHEDULED"));
  }

  @Test
  @DisplayName("이 기능 전에 등록한 항목은 등록한 다음 날부터 적용한 것으로 본다")
  void legacySettingAppliesFromDayAfterCreation() throws Exception {
    at(LocalDate.of(2026, 5, 15));
    fixtures.recurringExpenses.recurringExpense(family, tax).name("기존").dayOfMonth(15).build();

    assertMonthStatus("2026-05", Map.of("기존", "NOT_APPLIED"));
    assertMonthStatus("2026-06", Map.of("기존", "SCHEDULED"));
    at(LocalDate.of(2026, 6, 16));
    assertMonthStatus("2026-06", Map.of("기존", "MISSED"));
  }

  @Test
  @DisplayName("실제 납부일이 빠른 항목부터 보이고 말일은 31일로 보며 같으면 등록한 순서다")
  void sortsByActualPayDay() throws Exception {
    setting("말일", RecurringExpenseSchedule.create(null, true, null, null), REGISTERED);
    setting("31일", auto(31), REGISTERED);
    setting("28일", auto(28), REGISTERED);
    setting("연간 5일", RecurringExpenseSchedule.create(5, null, List.of(6), null), REGISTERED);
    setting("10일 확인", confirmOn(10), REGISTERED);

    list("2026-06")
        .andExpect(
            jsonPath("$.data.items[*].name", contains("연간 5일", "10일 확인", "28일", "말일", "31일")))
        .andExpect(jsonPath("$.data.items[*].dayOfMonth", contains(5, 10, 28, 31, 31)))
        .andExpect(jsonPath("$.data.items[3].dueDate").value("2026-06-30"));
  }

  @Test
  @DisplayName("월 고정비 합계는 그 달에 내는 항목의 설정 금액만 더하고 목록과 합계의 달이 같다")
  void sumsOnlySettingsPaidInMonth() throws Exception {
    create(Map.of("dayOfMonth", 10, "amount", 50000));
    create(Map.of("dayOfMonth", 15, "payMonths", List.of(6, 12), "recordMode", "CONFIRM"));
    String ended = createdUuid(Map.of("dayOfMonth", 1, "amount", 999));
    end(ended);
    at(LocalDate.of(2026, 7, 1));

    list("2026-06").andExpect(jsonPath("$.data.totalMonthlyAmount").value(200000));
    list("2026-07").andExpect(jsonPath("$.data.totalMonthlyAmount").value(50000));
    list(null).andExpect(jsonPath("$.data.totalMonthlyAmount").value(50000));
    monthlyTotal("2026-06").andExpect(jsonPath("$.data").value(200000));
    monthlyTotal("2026-07").andExpect(jsonPath("$.data").value(50000));
    monthlyTotal(null).andExpect(jsonPath("$.data").value(50000));
  }

  @ParameterizedTest(name = "month={0}")
  @ValueSource(strings = {"2026-6", "2026-13", "202606", "2026-06-01", ""})
  @DisplayName("조회 월 형식이 틀리면 목록과 합계 모두 400 C001 이다")
  void rejectsInvalidMonth(String month) throws Exception {
    list(month).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("C001"));
    monthlyTotal(month)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("C001"));
  }

  @Test
  @DisplayName("확인 대기는 조회한 달과 관계없이 오늘 기준으로 예정일 순서로 보인다")
  void listsPendingConfirmationsAsOfToday() throws Exception {
    setting("3일", confirmOn(3), REGISTERED);
    setting("25일", confirmOn(25), REGISTERED);
    at(LocalDate.of(2026, 6, 27));

    for (String month : new String[] {null, "2027-03"}) {
      list(month)
          .andExpect(
              jsonPath(
                  "$.data.pendingConfirmations[*].dueDate",
                  contains("2026-05-03", "2026-05-25", "2026-06-03", "2026-06-25", "2026-07-03")))
          .andExpect(jsonPath("$.data.pendingConfirmations[4].yearMonth").value("2026-07"));
    }
  }

  // ---------- 확인해서 기록 ----------

  @Test
  @DisplayName("150,000원 대기를 155,610원으로 확인하면 지출은 155,610원이고 설정 금액은 150,000원으로 남는다")
  void confirmsWithChangedAmount() throws Exception {
    String uuid = createdUuid(Map.of("dayOfMonth", 15, "recordMode", "CONFIRM"));
    at(LocalDate.of(2026, 5, 20));

    confirm(uuid, "2026-05", "155610", null)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.amount").value(155610))
        .andExpect(jsonPath("$.data.date").value("2026-05-15T00:00:00"))
        .andExpect(jsonPath("$.data.description").value("자동차세"))
        .andExpect(jsonPath("$.data.category.name").value("세금과 공과금"))
        .andExpect(jsonPath("$.data.userUuid").value(owner.getUuid().getValue()))
        .andExpect(jsonPath("$.data.recurringExpenseUuid").value(uuid));

    list(null)
        .andExpect(jsonPath("$.data.items[0].amount").value(150000))
        .andExpect(jsonPath("$.data.items[0].monthStatus").value("RECORDED"))
        .andExpect(jsonPath("$.data.items[0].generatedThisMonth").value(true))
        .andExpect(jsonPath("$.data.totalMonthlyAmount").value(150000))
        .andExpect(jsonPath("$.data.pendingConfirmations", empty()));
  }

  @Test
  @DisplayName("확인해서 기록한 지출은 월 예산 사용액에 들어가지 않고 카테고리 합계에는 들어간다")
  void confirmedExpenseIsOutsideBudget() throws Exception {
    String uuid = createdUuid(Map.of("dayOfMonth", 15, "recordMode", "CONFIRM"));
    at(LocalDate.of(2026, 5, 20));
    confirm(uuid, "2026-05", "155610", null).andExpect(status().isCreated());

    String dashboard = "/api/v1/families/{familyUuid}/dashboard";
    mockMvc
        .perform(
            get(dashboard + "/budget-summary", family.getUuid().getValue())
                .param("year", "2026")
                .param("month", "5"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.total.spent").value(0));
    mockMvc
        .perform(
            get(dashboard + "/expenses/by-category", family.getUuid().getValue())
                .param("startDate", "2026-05-01")
                .param("endDate", "2026-05-31"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.categoryStats[0].categoryName").value("세금과 공과금"))
        .andExpect(jsonPath("$.data.categoryStats[0].totalAmount").value(155610));
  }

  @Test
  @DisplayName("이미 기록한 달을 다시 확인하면 409 RE003 이고, 기록한 지출을 지워도 대기로 돌아오지 않는다")
  void rejectsRecordedMonth() throws Exception {
    String uuid = createdUuid(Map.of("dayOfMonth", 15, "recordMode", "CONFIRM"));
    at(LocalDate.of(2026, 5, 20));
    String expense =
        dataUuid(confirm(uuid, "2026-05", "150000", null).andExpect(status().isCreated()));

    confirm(uuid, "2026-05", "150000", null)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("RE003"));

    mockMvc
        .perform(
            delete(
                "/api/v1/families/{familyUuid}/expenses/{uuid}",
                family.getUuid().getValue(),
                expense))
        .andExpect(status().isOk());
    list(null)
        .andExpect(jsonPath("$.data.items[0].monthStatus").value("RECORDED"))
        .andExpect(jsonPath("$.data.pendingConfirmations", empty()));
    confirm(uuid, "2026-05", "150000", null)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("RE003"));
    assertThat(expenseCount(uuid)).isEqualTo(1);
  }

  @Test
  @DisplayName("월별 유일 키가 아닌 제약을 어겨 저장하지 못하면 이미 기록한 달이라고 답하지 않는다")
  void doesNotReportOtherConstraintAsRecorded() throws Exception {
    String uuid = createdUuid(Map.of("dayOfMonth", 15, "recordMode", "CONFIRM"));
    at(LocalDate.of(2026, 5, 20));
    jdbcTemplate.execute(
        "ALTER TABLE expenses ADD CONSTRAINT chk_test_confirm CHECK (amount <> 155610)");
    try {
      confirm(uuid, "2026-05", "155610", null).andExpect(status().is5xxServerError());
    } finally {
      jdbcTemplate.execute("ALTER TABLE expenses DROP CONSTRAINT chk_test_confirm");
    }

    list(null).andExpect(jsonPath("$.data.items[0].monthStatus").value("PENDING"));
  }

  @Test
  @DisplayName("1월 3일 건은 12월 27일부터 확인할 수 있고 12월 날짜로 기록해도 1월 납부로 남는다")
  void confirmsNextYearInDecember() throws Exception {
    String uuid =
        createdUuid(Map.of("dayOfMonth", 3, "payMonths", List.of(1), "recordMode", "CONFIRM"));
    at(LocalDate.of(2026, 12, 26));
    list(null).andExpect(jsonPath("$.data.pendingConfirmations", empty()));
    confirm(uuid, "2027-01", "150000", null)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("RE004"));

    at(LocalDate.of(2026, 12, 27));
    list(null)
        .andExpect(jsonPath("$.data.items[0].monthStatus").value("NOT_DUE"))
        .andExpect(jsonPath("$.data.pendingConfirmations[0].yearMonth").value("2027-01"));
    confirm(uuid, "2027-01", "150000", "2026-12-27")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.date").value("2026-12-27T00:00:00"));

    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT \"year_month\" FROM expenses WHERE recurring_expense_uuid = ?",
                String.class,
                uuid))
        .isEqualTo("2027-01");
    list("2027-01").andExpect(jsonPath("$.data.items[0].monthStatus").value("RECORDED"));
  }

  @ParameterizedTest(name = "오늘 {0}, 날짜 {1} 이면 {2}")
  @CsvSource({
    "2026-12-27, 2026-11-30, 400",
    "2026-12-27, 2026-12-01, 201",
    "2026-12-27, 2027-01-03, 201",
    "2026-12-27, 2027-01-04, 400",
    "2027-02-20, 2027-02-20, 201",
    "2027-02-20, 2027-02-21, 400",
  })
  @DisplayName("1월 3일 건의 날짜는 12월 1일부터 오늘과 예정일 가운데 늦은 날까지 고를 수 있다")
  void limitsConfirmDate(LocalDate today, String date, int expectedStatus) throws Exception {
    String uuid =
        createdUuid(Map.of("dayOfMonth", 3, "payMonths", List.of(1), "recordMode", "CONFIRM"));
    at(today);

    ResultActions result =
        confirm(uuid, "2027-01", "150000", date).andExpect(status().is(expectedStatus));

    if (expectedStatus == 400) {
      result.andExpect(jsonPath("$.code").value("E003"));
    }
    assertThat(expenseCount(uuid)).isEqualTo(expectedStatus == 201 ? 1 : 0);
  }

  @Test
  @DisplayName("12월 31일 건은 1월 31일까지 확인을 기다리고 2월 1일이 되면 기록 없이 사라진다")
  void pendingExpiresAfterNextMonth() throws Exception {
    final String uuid =
        createdUuid(Map.of("dayOfMonth", 31, "payMonths", List.of(12), "recordMode", "CONFIRM"));

    at(LocalDate.of(2027, 1, 31));
    scheduler.generateRecurringExpenses();
    list(null)
        .andExpect(jsonPath("$.data.pendingConfirmations[0].dueDate").value("2026-12-31"))
        .andExpect(jsonPath("$.data.pendingConfirmations[0].yearMonth").value("2026-12"));

    at(LocalDate.of(2027, 2, 1));
    list("2026-12")
        .andExpect(jsonPath("$.data.pendingConfirmations", empty()))
        .andExpect(jsonPath("$.data.items[0].monthStatus").value("MISSED"));
    confirm(uuid, "2026-12", "150000", null)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("RE004"));
    assertThat(expenseCount(uuid)).isZero();
  }

  @Test
  @DisplayName("자동 기록 항목과 납부하지 않는 달은 확인할 수 없어 400 RE004 이다")
  void rejectsNotConfirmable() throws Exception {
    String automatic = createdUuid(Map.of("dayOfMonth", 15));
    String yearly =
        createdUuid(Map.of("dayOfMonth", 15, "payMonths", List.of(12), "recordMode", "CONFIRM"));
    at(LocalDate.of(2026, 5, 20));

    for (String uuid : List.of(automatic, yearly)) {
      confirm(uuid, "2026-05", "150000", null)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("RE004"));
    }
  }

  @ParameterizedTest(name = "{0}")
  @ValueSource(
      strings = {
        "{\"yearMonth\": \"2026-05\"}",
        "{\"yearMonth\": \"2026-05\", \"amount\": 0}",
        "{\"yearMonth\": \"2026-05\", \"amount\": -1}",
        "{\"yearMonth\": \"2026-05\", \"amount\": 1.234}",
        "{\"yearMonth\": \"2026-05\", \"amount\": 12345678901}",
        "{\"amount\": 1000}",
        "{\"yearMonth\": \"2026-5\", \"amount\": 1000}",
        "{\"yearMonth\": \"2026-05\", \"amount\": 1000, \"date\": \"2026-02-30\"}",
      })
  @DisplayName("확인 요청의 금액, 달, 날짜가 잘못되면 400 이고 기록하지 않는다")
  void rejectsInvalidConfirmBody(String body) throws Exception {
    String uuid = createdUuid(Map.of("dayOfMonth", 15, "recordMode", "CONFIRM"));
    at(LocalDate.of(2026, 5, 20));

    confirm(uuid, body).andExpect(status().isBadRequest());

    assertThat(expenseCount(uuid)).isZero();
  }

  @Test
  @DisplayName("다른 구성원이 등록한 항목도 확인할 수 있고 지출의 작성자는 확인한 사람이다")
  void memberConfirmsSettingOfAnotherMember() throws Exception {
    final String uuid = createdUuid(Map.of("dayOfMonth", 15, "recordMode", "CONFIRM"));
    User member = fixtures.users.user().build();
    familyMemberRepository.save(
        FamilyMember.builder().familyUuid(family.getUuid()).userUuid(member.getUuid()).build());
    at(LocalDate.of(2026, 5, 20));
    fixtures.users.setSecurityContext(member);

    confirm(uuid, "2026-05", "150000", null)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.userUuid").value(member.getUuid().getValue()));
  }

  @Test
  @DisplayName("다른 가족의 항목은 볼 수 없고 자기 가족 주소로 확인해도 404 RE001 이다")
  void hidesSettingOfOtherFamily() throws Exception {
    final String uuid = createdUuid(Map.of("dayOfMonth", 15, "recordMode", "CONFIRM"));
    at(LocalDate.of(2026, 5, 20));
    User stranger = fixtures.users.user().build();
    final Family otherFamily = fixtures.families.family().owner(stranger).build();
    fixtures.users.setSecurityContext(stranger);

    list(null).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("F003"));
    confirm(uuid, "2026-05", "150000", null)
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("F003"));

    family = otherFamily;
    list(null).andExpect(jsonPath("$.data.items", empty()));
    confirm(uuid, "2026-05", "150000", null)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("RE001"));
    assertThat(expenseCount(uuid)).isZero();
  }

  @Test
  @DisplayName("종료하면 확인 대기가 사라지고 확인은 404 이며 이미 기록한 지출은 남는다")
  void endingStopsConfirmation() throws Exception {
    String uuid = createdUuid(Map.of("dayOfMonth", 15, "recordMode", "CONFIRM"));
    at(LocalDate.of(2026, 5, 20));
    confirm(uuid, "2026-05", "150000", null).andExpect(status().isCreated());
    at(LocalDate.of(2026, 6, 10));
    list(null).andExpect(jsonPath("$.data.pendingConfirmations.length()").value(1));

    end(uuid);

    list(null).andExpect(jsonPath("$.data.pendingConfirmations", empty()));
    confirm(uuid, "2026-06", "150000", null)
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("RE001"));
    assertThat(
            count(
                "SELECT COUNT(*) FROM expenses WHERE status = 'ACTIVE'"
                    + " AND recurring_expense_uuid = ?",
                uuid))
        .isEqualTo(1);
  }

  @Test
  @DisplayName("카테고리를 지우면 확인 대기가 기본 카테고리로 보이고 그 카테고리로 기록한다")
  void confirmsWithDefaultCategoryAfterCategoryDeletion() throws Exception {
    final String uuid = createdUuid(Map.of("dayOfMonth", 15, "recordMode", "CONFIRM"));
    at(LocalDate.of(2026, 5, 20));
    categoryService.deleteCategory(owner.getUuid(), family.getUuid(), tax.getUuid().getValue());
    String defaultCategory =
        categoryRepository
            .getDefaultCategoryByFamily(family.getUuid(), CategoryType.EXPENSE)
            .orElseThrow()
            .getUuid()
            .getValue();

    list(null)
        .andExpect(jsonPath("$.data.pendingConfirmations[0].categoryUuid").value(defaultCategory));
    confirm(uuid, "2026-05", "150000", null)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.categoryUuid").value(defaultCategory));
  }

  // ---------- 도우미 ----------

  private void at(LocalDate date) {
    clock.setTo(date.atTime(9, 0));
  }

  private static RecurringExpenseSchedule auto(int day) {
    return monthly(day, AUTO);
  }

  private static RecurringExpenseSchedule confirmOn(int day) {
    return monthly(day, CONFIRM);
  }

  private static RecurringExpenseSchedule monthly(int day, RecurringExpenseRecordMode mode) {
    return RecurringExpenseSchedule.create(day, null, null, mode);
  }

  private String setting(String name, RecurringExpenseSchedule schedule, LocalDate effectiveFrom) {
    return fixtures
        .recurringExpenses
        .recurringExpense(family, tax)
        .user(owner)
        .name(name)
        .schedule(schedule, effectiveFrom)
        .build()
        .getUuid()
        .getValue();
  }

  private ResultActions create(Map<?, ?> fields) throws Exception {
    Map<Object, Object> body = new HashMap<>();
    body.put("categoryUuid", tax.getUuid().getValue());
    body.put("name", "자동차세");
    body.put("amount", 150000);
    body.putAll(fields);
    return mockMvc.perform(
        post(BASE, family.getUuid().getValue())
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(body)));
  }

  private String createdUuid(Map<?, ?> fields) throws Exception {
    return dataUuid(create(fields).andExpect(status().isCreated()));
  }

  private String dataUuid(ResultActions result) throws Exception {
    return objectMapper
        .readTree(result.andReturn().getResponse().getContentAsString())
        .path("data")
        .path("uuid")
        .asText();
  }

  private ResultActions update(String uuid, Map<String, ?> body) throws Exception {
    return mockMvc.perform(
        put(BASE + "/{uuid}", family.getUuid().getValue(), uuid)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(body)));
  }

  private void end(String uuid) throws Exception {
    mockMvc
        .perform(delete(BASE + "/{uuid}", family.getUuid().getValue(), uuid))
        .andExpect(status().isOk());
  }

  private ResultActions list(String month) throws Exception {
    return getWithMonth(BASE, month);
  }

  private ResultActions monthlyTotal(String month) throws Exception {
    return getWithMonth(BASE + "/monthly-total", month);
  }

  private ResultActions getWithMonth(String path, String month) throws Exception {
    var request = get(path, family.getUuid().getValue());
    return mockMvc.perform(month != null ? request.param("month", month) : request);
  }

  private ResultActions confirm(String uuid, String yearMonth, String amount, String date)
      throws Exception {
    Map<String, Object> body = new HashMap<>();
    body.put("yearMonth", yearMonth);
    body.put("amount", new BigDecimal(amount));
    if (date != null) {
      body.put("date", date);
    }
    return confirm(uuid, objectMapper.writeValueAsString(body));
  }

  private ResultActions confirm(String uuid, String body) throws Exception {
    return mockMvc.perform(
        post(BASE + "/{uuid}/confirm", family.getUuid().getValue(), uuid)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private void assertMonthStatus(String month, Map<String, String> expected) throws Exception {
    var items =
        objectMapper
            .readTree(
                list(month)
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString())
            .path("data")
            .path("items");
    Map<String, String> actual = new HashMap<>();
    items.forEach(
        item -> actual.put(item.path("name").asText(), item.path("monthStatus").asText()));
    assertThat(actual).isEqualTo(expected);
  }

  private int expenseCount(String recurringUuid) {
    return count("SELECT COUNT(*) FROM expenses WHERE recurring_expense_uuid = ?", recurringUuid);
  }

  private int count(String sql, Object... args) {
    return jdbcTemplate.queryForObject(sql, Integer.class, args);
  }
}
