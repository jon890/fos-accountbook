package com.bifos.accountbook.cardimport.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bifos.accountbook.category.application.service.CategoryService;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.config.CacheConfig;
import com.bifos.accountbook.expense.application.event.ExpenseCreatedEvent;
import com.bifos.accountbook.expense.application.service.ExpenseService;
import com.bifos.accountbook.expense.domain.entity.Expense;
import com.bifos.accountbook.family.application.dto.CreateFamilyRequest;
import com.bifos.accountbook.family.application.service.FamilyService;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.entity.FamilyMember;
import com.bifos.accountbook.family.domain.repository.FamilyMemberRepository;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.family.domain.value.FamilyMemberRole;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseSchedule;
import com.bifos.accountbook.shared.AbstractControllerTest;
import com.bifos.accountbook.shared.MutableClock;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.util.RawValue;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;

@DisplayName("카드 거래 가져오기 API 통합 테스트")
@Import(MutableClock.Config.class)
@RecordApplicationEvents
@ExtendWith(OutputCaptureExtension.class)
class CardTransactionControllerTest extends AbstractControllerTest {

  @Autowired private FamilyService familyService;
  @Autowired private FamilyRepository familyRepository;
  @Autowired private FamilyMemberRepository familyMemberRepository;
  @Autowired private CategoryRepository categoryRepository;
  @Autowired private CategoryService categoryService;
  @Autowired private CacheManager cacheManager;
  @Autowired private ExpenseService expenseService;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private MutableClock clock;
  @Autowired private ApplicationEvents events;

  private CustomUuid userUuid;
  private Family family;
  private Category food;

  @BeforeEach
  void setUp() {
    clock.setTo(LocalDateTime.of(2026, 12, 25, 10, 0));
    userUuid = fixtures.getDefaultUser().getUuid();
    family = newFamily(userUuid);
    food = fixtures.categories.category(family).name("카페").build();
  }

  // ===== REQ1 =====

  @Test
  @DisplayName("미리보기는 가계부를 바꾸지 않고, 이어서 등록하면 분류가 미리보기와 같다")
  void previewThenRegister() throws Exception {
    expense("2026-12-23T08:00:00", 12000, "저녁 장보기");
    expense("2026-12-24T08:00:00", 7000, "점심");
    expense("2026-12-24T09:00:00", 7000, "저녁");
    ObjectNode request =
        request(
            purchase(1, 4500).put("approvalNumber", "11112222").put("paymentMethodName", "새 카드"),
            purchase(2, 12000).put("merchant", "예시마트"),
            purchase(3, 7000).put("merchant", "예시식당"),
            line(4, "cancellation", 30000),
            line(5, "card_bill", 800000));

    JsonNode preview = data(preview(request).andExpect(status().isOk()));
    assertThat(count("card_transactions")).isZero();
    assertThat(count("payment_methods")).isZero();
    assertThat(count("expenses")).isEqualTo(3);

    JsonNode registered = data(register(request).andExpect(status().isOk()));

    assertThat(preview.get("applied").asBoolean()).isFalse();
    assertThat(registered.get("applied").asBoolean()).isTrue();
    assertThat(preview.at("/newTransactions/0/uuid").isNull()).isTrue();
    assertThat(registered.at("/newTransactions/0/uuid").asText()).hasSize(36);
    assertThat(withoutSavedValues(registered)).isEqualTo(withoutSavedValues(preview));
    assertThat(registered.at("/newTransactions/0/rowIndex").asInt()).isEqualTo(1);
    assertThat(registered.at("/alreadyRegistered/0/matchedBy").asText()).isEqualTo("linked");
    assertThat(registered.at("/possibleMatches/0/reason").asText()).isEqualTo("several_records");
    assertThat(registered.at("/possibleMatches/0/candidates")).hasSize(2);
    assertThat(registered.at("/cancellations/0/status").asText()).isEqualTo("not_recorded");
    assertThat(registered.at("/skipped/0/reason").asText()).isEqualTo("card_bill");
    assertThat(registered.at("/newPaymentMethods/0").asText()).isEqualTo("새 카드");
    assertThat(count("expenses")).isEqualTo(4);
  }

  @Test
  @DisplayName("새 지출은 시각, 카테고리, 결제수단, 작성자와 함께 저장하고 시각이 없으면 낮 12시로 저장한다")
  void savesNewExpense() throws Exception {
    data(
        register(
            request(
                purchase(1, 4500)
                    .put("time", "13:12")
                    .put("categoryUuid", food.getUuid().getValue())
                    .put("paymentMethodName", " 생활비  카드 "),
                purchase(2, 9000).put("paymentMethodName", "생활비 카드"))));

    List<Map<String, Object>> rows =
        jdbcTemplate.queryForList(
            "SELECT e.description, e.amount, e.date, e.category_uuid, e.user_uuid, p.name"
                + " FROM expenses e JOIN payment_methods p ON p.uuid = e.payment_method_uuid"
                + " ORDER BY e.amount");
    assertThat(rows).hasSize(2);
    assertThat(rows.get(0).get("description")).isEqualTo("예시카페");
    assertThat(rows.get(0).get("date").toString()).startsWith("2026-12-24 13:12");
    assertThat(rows.get(0).get("category_uuid")).isEqualTo(food.getUuid().getValue());
    assertThat(rows.get(0).get("user_uuid")).isEqualTo(userUuid.getValue());
    assertThat(rows.get(0).get("name")).isEqualTo("생활비 카드");
    assertThat(rows.get(1).get("date").toString()).startsWith("2026-12-24 12:00");
    assertThat(rows.get(1).get("category_uuid")).isEqualTo(defaultCategory().getUuid().getValue());
    assertThat(count("payment_methods")).isEqualTo(1);
    assertThat(events.stream(ExpenseCreatedEvent.class)).hasSize(2);
  }

  @Test
  @DisplayName("카테고리가 없거나 수입용이거나 다른 가족의 것이면 기본 지출 카테고리로 넣고 알린다")
  void defaultsCategory() throws Exception {
    Category income =
        fixtures.categories.category(family).name("급여").type(CategoryType.INCOME).build();
    Category other = fixtures.categories.category(newFamily(userUuid)).name("남의 것").build();

    JsonNode result =
        data(
            register(
                request(
                    purchase(1, 1000).put("categoryUuid", food.getUuid().getValue()),
                    purchase(2, 2000),
                    purchase(3, 3000).put("categoryUuid", income.getUuid().getValue()),
                    purchase(4, 4000).put("categoryUuid", other.getUuid().getValue()))));

    assertThat(result.at("/newTransactions/0/categoryName").asText()).isEqualTo("카페");
    assertThat(result.at("/newTransactions/0/categoryDefaulted").asBoolean()).isFalse();
    for (int i = 1; i < 4; i++) {
      JsonNode item = result.get("newTransactions").get(i);
      assertThat(item.get("categoryName").asText()).isEqualTo(defaultCategory().getName());
      assertThat(item.get("categoryDefaulted").asBoolean()).isTrue();
    }
  }

  @Test
  @DisplayName("고른 카테고리가 이미 지워졌는데 지우기 전의 목록이 캐시에 남아 있어도, 지운 카테고리로 저장하지 않고 기본 지출 카테고리로 넣는다")
  void defaultsDeletedCategoryDespiteStaleCache() throws Exception {
    String familyUuid = family.getUuid().getValue();
    // 삭제가 커밋되기 전에 목록을 읽은 다른 요청이, 삭제가 캐시를 비운 뒤에 그 목록을 캐시에 넣은 상태를 만든다
    List<Category> beforeDelete = categoryRepository.findAllByFamilyUuid(family.getUuid());
    categoryService.deleteCategory(userUuid, family.getUuid(), food.getUuid().getValue());
    cacheManager.getCache(CacheConfig.CATEGORIES_CACHE).put(familyUuid, beforeDelete);
    ObjectNode request = request(purchase(1, 4500).put("categoryUuid", food.getUuid().getValue()));

    JsonNode previewed = data(preview(request)).at("/newTransactions/0");
    JsonNode registered = data(register(request)).at("/newTransactions/0");

    for (JsonNode item : List.of(previewed, registered)) {
      assertThat(item.get("categoryDefaulted").asBoolean()).isTrue();
      assertThat(item.get("categoryName").asText()).isEqualTo(defaultCategory().getName());
    }
    assertThat(jdbcTemplate.queryForList("SELECT category_uuid FROM expenses", String.class))
        .containsExactly(defaultCategory().getUuid().getValue());
  }

  // ===== REQ2 =====

  @Test
  @DisplayName("같은 내역을 두 번 등록해도 한 건씩이고, 지운 지출은 다시 가져와도 되살아나지 않는다")
  void registersOnce() throws Exception {
    ObjectNode request =
        request(purchase(1, 4500).put("approvalNumber", "ab12cd"), purchase(2, 9000));
    JsonNode first = data(register(request));
    String deleted = first.at("/newTransactions/0/uuid").asText();
    expenseService.deleteExpense(userUuid, family.getUuid(), CustomUuid.from(deleted));

    JsonNode second = data(register(request));

    assertThat(second.get("newTransactions")).isEmpty();
    assertThat(second.at("/alreadyRegistered/0/matchedBy").asText())
        .isEqualTo("transaction_number");
    assertThat(second.at("/alreadyRegistered/0/record/deleted").asBoolean()).isTrue();
    assertThat(second.at("/alreadyRegistered/0/record/createdByImport").asBoolean()).isTrue();
    assertThat(second.at("/alreadyRegistered/0/transactionNumber").asText())
        .isEqualTo("A:lotte:AB12CD:2026-12-24:-");
    assertThat(count("expenses")).isEqualTo(2);
    assertThat(count("card_transactions")).isEqualTo(2);
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT status FROM expenses WHERE uuid = ?", String.class, deleted))
        .isEqualTo("DELETED");
  }

  @Test
  @DisplayName("대조에서 보지 못한 같은 번호가 저장돼 있으면 409 로 거절하고 앞서 저장한 것도 모두 되돌리며 번호를 로그에 남기지 않는다")
  void rollsBackOnConflict(CapturedOutput output) throws Exception {
    // 번호의 날짜와 다른 날짜로 저장된 행은 대조할 기간 밖이라 유일 키만 막는다
    insertCard("A:lotte:11112222:2026-12-24:-", LocalDate.of(2020, 1, 1));

    register(
            request(
                purchase(1, 9000).put("paymentMethodName", "새 카드"),
                purchase(2, 4500).put("approvalNumber", "11112222")))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CI001"));

    assertThat(count("expenses")).isZero();
    assertThat(count("payment_methods")).isZero();
    assertThat(count("card_transactions")).isEqualTo(1);
    // SQL 인자를 찍는 p6spy 는 운영에서 꺼져 있다. DB 오류 메시지를 찍는 로거를 본다
    assertThat(output.getAll()).doesNotContain("Unique index or primary key violation");
  }

  // ===== REQ3 =====

  @Test
  @DisplayName("어제 적은 같은 금액의 지출이 하나뿐이면 연결만 하고 그 행은 수정 시각까지 그대로다")
  void linksWithoutChangingExpense() throws Exception {
    Expense expense = expense("2026-12-23T08:00:00", 4500, "아침 커피");
    final Map<String, Object> before = expenseRow(expense);
    clock.setTo(LocalDateTime.of(2026, 12, 25, 11, 0));

    JsonNode result = data(register(request(purchase(1, 4500).put("paymentMethodName", "새 카드"))));

    JsonNode record = result.at("/alreadyRegistered/0/record");
    assertThat(record.get("uuid").asText()).isEqualTo(expense.getUuid().getValue());
    assertThat(record.get("description").asText()).isEqualTo("아침 커피");
    assertThat(record.get("amount").decimalValue().toPlainString()).isEqualTo("4500");
    assertThat(record.get("createdByImport").asBoolean()).isFalse();
    assertThat(expenseRow(expense)).isEqualTo(before);
    assertThat(count("expenses")).isEqualTo(1);
    assertThat(count("payment_methods")).isZero();
    assertThat(count("expense_revisions")).isZero();
    assertThat(events.stream(ExpenseCreatedEvent.class)).isEmpty();
  }

  // ===== REQ4 =====

  @Test
  @DisplayName("이틀에 걸친 같은 금액 지출이 둘이면 묻고, 답에 따라 새로 넣거나 고른 지출에 연결한다")
  void answersPossibleMatch() throws Exception {
    final Expense yesterday = expense("2026-12-23T08:00:00", 4500, "점심");
    expense("2026-12-24T08:00:00", 4500, "저녁");
    ObjectNode request =
        request(
            purchase(1, 4500),
            purchase(2, 4500).put("approvalNumber", "33334444").put("merchant", "예시마트"));
    JsonNode asked = data(register(request));
    assertThat(asked.get("possibleMatches")).hasSize(2);
    assertThat(count("card_transactions")).isZero();

    JsonNode answered =
        data(
            register(
                withAnswers(
                    request,
                    answer(asked.at("/possibleMatches/0/transactionNumber").asText(), "create"),
                    answer(asked.at("/possibleMatches/1/transactionNumber").asText(), "link")
                        .put("recordType", "expense")
                        .put("recordUuid", yesterday.getUuid().getValue().toUpperCase()))));

    assertThat(answered.at("/newTransactions/0/rowIndex").asInt()).isEqualTo(1);
    assertThat(answered.at("/alreadyRegistered/0/record/uuid").asText())
        .isEqualTo(yesterday.getUuid().getValue());
    assertThat(count("expenses")).isEqualTo(3);
    assertThat(count("card_transactions")).isEqualTo(2);
  }

  @Test
  @DisplayName("다른 가족의 지출에 연결하라는 답은 쓰지 않고, 그 기록으로 취소를 끝내면 거절한다")
  void rejectsOtherFamilyRecord() throws Exception {
    Family other = newFamily(userUuid);
    Expense others =
        fixtures
            .expenses
            .expense(other, fixtures.categories.category(other).name("남의 것").build())
            .amount(new BigDecimal("4500"))
            .date(LocalDateTime.of(2026, 12, 24, 8, 0))
            .build();
    ObjectNode request = request(purchase(1, 4500), line(2, "cancellation", 1000));
    JsonNode preview = data(preview(request));

    JsonNode linked =
        data(
            register(
                withAnswers(
                    request,
                    answer(preview.at("/newTransactions/0/transactionNumber").asText(), "link")
                        .put("recordType", "expense")
                        .put("recordUuid", others.getUuid().getValue()))));
    assertThat(linked.at("/possibleMatches/0/reason").asText()).isEqualTo("resolution_failed");
    assertThat(count("card_transactions")).isZero();

    register(
            withAnswers(
                request,
                answer(preview.at("/cancellations/0/transactionNumber").asText(), "close")
                    .put("recordType", "expense")
                    .put("recordUuid", others.getUuid().getValue())))
        .andExpect(status().isBadRequest());
    assertThat(count("card_cancellations")).isZero();
  }

  @Test
  @DisplayName("기록될 예정이거나 확인을 기다리는 정기 지출이 있으면 넣지 않고 예정 건을 알린다")
  void waitsForRecurringExpense() throws Exception {
    fixtures
        .recurringExpenses
        .recurringExpense(family, food)
        .name("예시구독")
        .amount(new BigDecimal("17000"))
        .schedule(schedule(26, RecurringExpenseRecordMode.AUTO), LocalDate.of(2026, 12, 1))
        .build();
    fixtures
        .recurringExpenses
        .recurringExpense(family, food)
        .name("관리비")
        .amount(new BigDecimal("210000"))
        .schedule(schedule(5, RecurringExpenseRecordMode.CONFIRM), LocalDate.of(2026, 12, 1))
        .build();

    JsonNode result =
        data(
            register(
                request(
                    purchase(1, 17000).put("date", "2026-12-25"),
                    purchase(2, 230000).put("merchant", "예시아파트 관리비"))));

    JsonNode subscription = result.at("/possibleMatches/0");
    assertThat(subscription.get("reason").asText()).isEqualTo("recurring_scheduled");
    assertThat(subscription.at("/scheduled/date").asText()).isEqualTo("2026-12-26");
    assertThat(subscription.at("/scheduled/awaitingConfirmation").asBoolean()).isFalse();
    JsonNode utility = result.at("/possibleMatches/1/scheduled");
    assertThat(utility.get("name").asText()).isEqualTo("관리비");
    assertThat(utility.get("awaitingConfirmation").asBoolean()).isTrue();
    assertThat(count("expenses")).isZero();
  }

  // ===== REQ5 =====

  @Test
  @DisplayName("3개월 할부 60만 원은 할부 한 건으로 넣고 지출은 만들지 않으며, 다시 가져와도 한 건이다")
  void savesInstallment() throws Exception {
    ObjectNode request =
        request(
            purchase(1, 600000)
                .put("merchant", "예시가전")
                .put("installmentMonths", 3)
                .put("paymentMethodName", "새 카드"));

    JsonNode created = data(register(request));

    assertThat(created.at("/newTransactions/0/recordType").asText()).isEqualTo("installment");
    assertThat(created.at("/newTransactions/0/firstPaymentMonth").asText()).isEqualTo("2027-01");
    assertThat(created.at("/newTransactions/0/categoryName").isNull()).isTrue();
    JsonNode again = data(register(request));
    JsonNode record = again.at("/alreadyRegistered/0/record");
    assertThat(record.get("recordType").asText()).isEqualTo("installment");
    assertThat(record.get("date").isNull()).isTrue();
    assertThat(record.get("startMonth").asText()).isEqualTo("2027-01");
    assertThat(record.get("netAmount").decimalValue().toPlainString()).isEqualTo("600000");
    assertThat(count("installments")).isEqualTo(1);
    assertThat(count("expenses")).isZero();
    assertThat(count("payment_methods")).isZero();
    assertThat(events.stream(ExpenseCreatedEvent.class)).isEmpty();
  }

  @Test
  @DisplayName("새 지출은 예산 합계에 들어가고, 할부 등록과 기존 지출 연결은 합계를 바꾸지 않는다")
  void changesBudgetTotalOnlyByNewExpense() throws Exception {
    expense("2026-12-23T08:00:00", 12000, "장보기");
    assertThat(budgetTotal()).isEqualByComparingTo("12000");

    data(
        register(
            request(
                purchase(1, 12000).put("merchant", "예시마트"),
                purchase(2, 600000).put("merchant", "예시가전").put("installmentMonths", 3))));
    assertThat(budgetTotal()).isEqualByComparingTo("12000");

    data(register(request(purchase(1, 4500))));
    assertThat(budgetTotal()).isEqualByComparingTo("16500");
  }

  // ===== REQ6 =====

  @Test
  @DisplayName("부분 취소는 원래 지출과 금액만 알리고, 환급을 적고 끝내면 다시 읽어도 묻지 않는다")
  void closesPartialCancellation() throws Exception {
    ObjectNode purchase = purchase(1, 50000).put("approvalNumber", "11112222");
    ObjectNode cancellation =
        line(2, "cancellation", 30000)
            .put("approvalNumber", "11112222")
            .put("date", "2026-12-25")
            .put("time", "10:05")
            .put("cardRef", "1234");
    data(register(request(purchase)));
    final List<Map<String, Object>> before = jdbcTemplate.queryForList("SELECT * FROM expenses");

    JsonNode asked = data(register(request(purchase, cancellation)));

    JsonNode item = asked.at("/cancellations/0");
    assertThat(item.get("status").asText()).isEqualTo("confirm_refund");
    assertThat(item.get("cancelTotal").decimalValue().toPlainString()).isEqualTo("30000");
    assertThat(item.at("/candidates/0/createdByImport").asBoolean()).isTrue();
    assertThat(jdbcTemplate.queryForList("SELECT * FROM expenses")).isEqualTo(before);
    assertThat(count("card_cancellations")).isZero();

    String expense = item.at("/candidates/0/uuid").asText();
    jdbcTemplate.update(
        "UPDATE expenses SET refund_amount = 30000, refunded_on = '2026-12-25' WHERE uuid = ?",
        expense);
    ObjectNode close =
        withAnswers(
            request(purchase, cancellation),
            answer(item.get("transactionNumber").asText(), "close")
                .put("recordType", "expense")
                .put("recordUuid", expense));
    for (int i = 0; i < 2; i++) {
      assertThat(data(register(close)).at("/cancellations/0/status").asText())
          .isEqualTo("already_handled");
    }
    assertThat(count("card_cancellations")).isEqualTo(1);

    ObjectNode otherScreen = line(1, "cancellation", 30000).put("date", "2026-12-25");
    assertThat(data(preview(request(otherScreen))).at("/cancellations/0/status").asText())
        .isEqualTo("already_handled");
  }

  @Test
  @DisplayName("끝낸 전액 취소의 구매만 빠지고 같은 요청의 다른 구매는 새로 들어가며, 기록 없이 끝낼 수도 있다")
  void excludesPurchaseOfClosedCancellation() throws Exception {
    final Expense manual = expense("2026-12-20T08:00:00", 4500, "예시카페");
    ObjectNode cancellation =
        line(1, "cancellation", 4500).put("approvalNumber", "11112222").put("date", "2026-12-24");
    JsonNode asked = data(register(request(cancellation)));
    assertThat(asked.at("/cancellations/0/status").asText()).isEqualTo("confirm_delete");
    String number = asked.at("/cancellations/0/transactionNumber").asText();
    data(register(withAnswers(request(cancellation), answer(number, "close"))));
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM card_cancellations WHERE record_uuid IS NULL AND"
                    + " record_type IS NULL AND closed_at = created_at",
                Integer.class))
        .isEqualTo(1);

    JsonNode result =
        data(
            register(
                request(
                    purchase(1, 4500).put("approvalNumber", "11112222").put("date", "2026-12-20"),
                    purchase(2, 4500)
                        .put("approvalNumber", "33334444")
                        .put("date", "2026-12-20"))));

    assertThat(result.at("/cancellations/0/rowIndex").asInt()).isEqualTo(1);
    assertThat(result.at("/cancellations/0/status").asText()).isEqualTo("already_handled");
    assertThat(result.at("/alreadyRegistered/0/record/uuid").asText())
        .isEqualTo(manual.getUuid().getValue());
    assertThat(count("card_transactions")).isEqualTo(1);
  }

  @Test
  @DisplayName("원래 구매가 석 달보다 오래됐어도 승인번호가 같으면 찾고, 다른 구성원이 다시 끝내면 같은 행의 기록, 시각, 답한 사람을 고친다")
  void findsOldPurchaseAndClosesAgain() throws Exception {
    data(
        register(
            request(
                purchase(1, 9000).put("approvalNumber", "11112222").put("date", "2026-06-01"))));
    ObjectNode cancellation =
        line(1, "cancellation", 3000).put("approvalNumber", "11112222").put("date", "2026-12-24");
    JsonNode asked = data(register(request(cancellation)));
    assertThat(asked.at("/cancellations/0/status").asText()).isEqualTo("confirm_refund");
    String number = asked.at("/cancellations/0/transactionNumber").asText();
    data(register(withAnswers(request(cancellation), answer(number, "close"))));

    clock.setTo(LocalDateTime.of(2026, 12, 25, 12, 0));
    ObjectNode both =
        request(
            purchase(2, 9000).put("approvalNumber", "11112222").put("date", "2026-12-20"),
            cancellation);
    JsonNode reopened = data(register(both));
    assertThat(reopened.at("/cancellations/0/status").asText()).isEqualTo("confirm_refund");
    String newExpense = reopened.at("/newTransactions/0/uuid").asText();
    assertThat(reopened.at("/cancellations/0/candidates/0/uuid").asText()).isEqualTo(newExpense);

    clock.setTo(LocalDateTime.of(2026, 12, 25, 13, 0));
    User member = fixtures.users.getOtherUser();
    familyMemberRepository.save(
        FamilyMember.builder()
            .familyUuid(family.getUuid())
            .userUuid(member.getUuid())
            .role(FamilyMemberRole.MEMBER)
            .build());
    fixtures.users.setSecurityContext(member);
    JsonNode closed =
        data(
            register(
                withAnswers(
                    both,
                    answer(number, "close")
                        .put("recordType", "expense")
                        .put("recordUuid", newExpense))));

    assertThat(closed.at("/cancellations/0/status").asText()).isEqualTo("already_handled");
    List<Map<String, Object>> rows =
        jdbcTemplate.queryForList(
            "SELECT user_uuid, record_uuid, closed_at FROM card_cancellations");
    assertThat(rows)
        .singleElement()
        .satisfies(
            row -> {
              assertThat(row.get("user_uuid")).isEqualTo(member.getUuid().getValue());
              assertThat(row.get("record_uuid")).isEqualTo(newExpense);
              assertThat(row.get("closed_at").toString()).startsWith("2026-12-25 13:00");
            });
  }

  @Test
  @DisplayName("같은 취소를 더 자세한 화면에서 다시 끝내면 행을 더하지 않고 번호와 빈 값을 채운다")
  void renumbersClosedCancellation() throws Exception {
    Expense first = expense("2026-12-10T08:00:00", 9000, "예시카페");
    expense("2026-12-20T08:00:00", 8000, "예시카페");
    ObjectNode plain = line(1, "cancellation", 3000);
    ObjectNode detailed =
        line(1, "cancellation", 3000)
            .put("approvalNumber", "11112222")
            .put("time", "10:05")
            .put("cardRef", "**34");
    for (ObjectNode cancellation : List.of(plain, detailed)) {
      JsonNode asked = data(preview(request(cancellation)));
      assertThat(asked.at("/cancellations/0/status").asText()).isEqualTo("confirm_original");
      data(
          register(
              withAnswers(
                  request(cancellation),
                  answer(asked.at("/cancellations/0/transactionNumber").asText(), "close")
                      .put("recordType", "expense")
                      .put("recordUuid", first.getUuid().getValue()))));
    }

    assertThat(
            jdbcTemplate.queryForList(
                "SELECT approval_number, card_ref FROM card_cancellations"
                    + " WHERE transaction_number LIKE 'C:lotte:11112222:%:1005:%'"
                    + " AND cancellation_time IS NOT NULL"))
        .singleElement()
        .satisfies(row -> assertThat(row).containsEntry("card_ref", "**34"));
    assertThat(count("card_cancellations")).isEqualTo(1);
  }

  // ===== REQ7 =====

  @Test
  @DisplayName("해외 결제는 원화로 저장하고 메모에 현지 금액을 남기며, 원화가 달라져도 다시 넣지 않는다")
  void savesForeignPurchase() throws Exception {
    JsonNode created =
        data(
            register(
                request(foreign(purchase(1, 17000)), foreign(purchase(2, 1).putNull("amount")))));
    assertThat(created.at("/skipped/0/reason").asText()).isEqualTo("krw_amount_missing");

    JsonNode again = data(register(request(foreign(purchase(1, 17300)))));

    assertThat(again.at("/alreadyRegistered/0/record/amount").decimalValue().toPlainString())
        .isEqualTo("17000");
    assertThat(jdbcTemplate.queryForList("SELECT description, amount FROM expenses"))
        .singleElement()
        .satisfies(
            row -> {
              assertThat(row.get("description")).isEqualTo("예시카페 (USD 12.34)");
              assertThat((BigDecimal) row.get("amount")).isEqualByComparingTo("17000");
            });
  }

  // ===== REQ8 과 입력 규칙 =====

  @Test
  @DisplayName("카드 구분값에 카드 번호 전체를 넣으면 거절하고 응답과 로그에 그 값을 남기지 않는다")
  void rejectsFullCardNumber(CapturedOutput output) throws Exception {
    String cardNumber = "9999888877776666";
    ObjectNode request =
        request(purchase(1, 4500).put("cardRef", cardNumber).put("approvalNumber", "11112222"));

    String body =
        register(request)
            .andExpect(status().isBadRequest())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(body).contains("cardRef").doesNotContain(cardNumber);
    assertThat(output.getAll()).doesNotContain(cardNumber).doesNotContain("11112222");
  }

  @Test
  @DisplayName("등록 로그에는 건수만 남기고 거래 번호, 가맹점, 금액은 남기지 않는다")
  void logsOnlyCounts(CapturedOutput output) throws Exception {
    data(
        register(
            request(
                purchase(1, 45678).put("approvalNumber", "11112222").put("merchant", "비밀가맹점"))));

    // SQL 인자를 찍는 p6spy 는 테스트와 로컬에서만 켜지므로 애플리케이션의 로그만 본다
    String applicationLogs =
        output
            .getAll()
            .lines()
            .filter(line -> line.contains(" c.b.a."))
            .collect(Collectors.joining(System.lineSeparator()));
    assertThat(applicationLogs)
        .contains("Card transactions classified")
        .doesNotContain("11112222")
        .doesNotContain("비밀가맹점")
        .doesNotContain("45678");
  }

  @ParameterizedTest(name = "{0} = {1}")
  @CsvSource(
      nullValues = "null",
      value = {
        "rowIndex, 0",
        "rowIndex, 1.5",
        "rowIndex, null",
        "kind, 'refund'",
        "kind, null",
        "approvalNumber, '123'",
        "approvalNumber, '1234567890123'",
        "approvalNumber, '12-456'",
        "date, null",
        "date, '2026-12-26'",
        "date, '2026-02-30'",
        "date, '20261224'",
        "date, '0001-01-01'",
        "time, '24:00'",
        "time, '13:12:30'",
        "amount, 0",
        "amount, -4500",
        "amount, 4500.5",
        "amount, 10000000000",
        "amount, 1e999999",
        "merchant, ' '",
        "merchant, null",
        "cardRef, '12345'",
        "cardRef, '123x'",
        "installmentMonths, 1",
        "installmentMonths, 61",
        "firstPaymentMonth, '2027-01'",
        "categoryUuid, 'not-a-uuid'",
        "paymentMethodName, ' '"
      })
  @DisplayName("칸의 규칙을 어기면 다른 줄이 올바라도 요청 전체를 400 으로 거절한다")
  void rejectsInvalidField(String field, String value) throws Exception {
    ObjectNode invalid = purchase(2, 9000);
    if (value == null) {
      invalid.putNull(field);
    } else if (List.of("rowIndex", "amount", "installmentMonths").contains(field)) {
      invalid.putRawValue(field, new RawValue(value));
    } else {
      invalid.put(field, value);
    }

    register(request(purchase(1, 4500), invalid))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("C001"));

    assertThat(count("expenses")).isZero();
  }

  @Test
  @DisplayName("모르는 카드사, 겹친 줄 번호, 빈 요청과 100건을 넘는 요청은 거절하고 100건은 받는다")
  void rejectsInvalidRequest() throws Exception {
    register(request(purchase(1, 4500)).put("cardCompany", "없는카드"))
        .andExpect(status().isBadRequest());
    register(request(purchase(1, 4500), purchase(1, 9000))).andExpect(status().isBadRequest());
    register(request()).andExpect(status().isBadRequest());
    register(request(purchases(101))).andExpect(status().isBadRequest());
    assertThat(count("expenses")).isZero();

    assertThat(data(register(request(purchases(100)))).get("newTransactions")).hasSize(100);
  }

  @Test
  @DisplayName("거래가 없는 날이 사이에 있어도 받는다")
  void acceptsDaysWithoutTransactions() throws Exception {
    JsonNode result =
        data(
            register(
                request(
                    purchase(1, 4500).put("date", "2026-12-01"),
                    purchase(2, 9000).put("date", "2026-12-24"))));

    assertThat(result.get("newTransactions")).hasSize(2);
  }

  @Test
  @DisplayName("요청에 없는 거래의 답, 확인하지 않은 답, 종류에 맞지 않는 답은 거절한다")
  void rejectsInvalidAnswers() throws Exception {
    ObjectNode request = request(purchase(1, 4500), line(2, "cancellation", 1000));
    JsonNode preview = data(preview(request));
    String bought = preview.at("/newTransactions/0/transactionNumber").asText();
    String cancelled = preview.at("/cancellations/0/transactionNumber").asText();
    String uuid = "00000000-0000-4000-8000-000000000010";

    List<ObjectNode> invalid =
        List.of(
            answer("A:lotte:99999999:2026-12-24:-", "create"),
            answer(bought, "create").put("confirmed", false),
            answer(bought, "close"),
            answer(bought, "link"),
            answer(bought, "link").put("recordType", "expense"),
            answer(bought, "link").put("recordType", "income").put("recordUuid", uuid),
            answer(bought, "create").put("recordType", "expense").put("recordUuid", uuid),
            answer(bought, "delete"),
            answer(cancelled, "create"),
            answer(cancelled, "close").put("recordUuid", uuid));
    for (ObjectNode answer : invalid) {
      register(withAnswers(request, answer)).andExpect(status().isBadRequest());
    }
    register(withAnswers(request, answer(bought, "create"), answer(bought, "create")))
        .andExpect(status().isBadRequest());
    assertThat(count("expenses")).isZero();
  }

  @Test
  @DisplayName("가족 구성원이 아니면 미리보기와 등록을 모두 거절한다")
  void rejectsNonMember() throws Exception {
    Family others =
        newFamily(
            fixtures.users.user().email("other@example.com").providerId("other").build().getUuid());

    for (String path : List.of("", "/preview")) {
      mockMvc
          .perform(
              post(
                      "/api/v1/families/{family}/card-transactions" + path,
                      others.getUuid().getValue())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(request(purchase(1, 4500)).toString()))
          .andExpect(status().isForbidden());
    }
    assertThat(count("expenses")).isZero();
  }

  // ===== 도우미 =====

  private BigDecimal budgetTotal() throws Exception {
    return body(mockMvc.perform(
            get("/api/v1/families/{family}/dashboard/budget-summary", family.getUuid().getValue())
                .param("year", "2026")
                .param("month", "12")))
        .at("/total/spent")
        .decimalValue();
  }

  private ResultActions preview(ObjectNode request) throws Exception {
    return send("/preview", request);
  }

  private ResultActions register(ObjectNode request) throws Exception {
    return send("", request);
  }

  private ResultActions send(String path, ObjectNode request) throws Exception {
    return mockMvc.perform(
        post("/api/v1/families/{family}/card-transactions" + path, family.getUuid().getValue())
            .contentType(MediaType.APPLICATION_JSON)
            .content(request.toString()));
  }

  private JsonNode data(ResultActions actions) throws Exception {
    actions
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.familyUuid").value(family.getUuid().getValue()));
    return body(actions);
  }

  private JsonNode body(ResultActions actions) throws Exception {
    String body = actions.andReturn().getResponse().getContentAsString();
    return objectMapper
        .reader()
        .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
        .readTree(body)
        .get("data");
  }

  private ObjectNode request(ObjectNode... lines) {
    ObjectNode request = objectMapper.createObjectNode().put("cardCompany", "lotte");
    ArrayNode transactions = request.putArray("transactions");
    for (ObjectNode line : lines) {
      transactions.add(line);
    }
    return request;
  }

  private ObjectNode purchase(int rowIndex, long amount) {
    return line(rowIndex, "purchase", amount);
  }

  private ObjectNode line(int rowIndex, String kind, long amount) {
    return objectMapper
        .createObjectNode()
        .put("rowIndex", rowIndex)
        .put("kind", kind)
        .put("date", "2026-12-24")
        .put("amount", amount)
        .put("merchant", "예시카페");
  }

  private ObjectNode foreign(ObjectNode line) {
    line.putObject("foreignAmount").put("currency", "USD").put("amount", 12.34);
    return line;
  }

  private ObjectNode[] purchases(int count) {
    ObjectNode[] lines = new ObjectNode[count];
    for (int i = 0; i < count; i++) {
      lines[i] = purchase(i + 1, 1000L + i);
    }
    return lines;
  }

  private ObjectNode answer(String transactionNumber, String action) {
    return objectMapper
        .createObjectNode()
        .put("transactionNumber", transactionNumber)
        .put("action", action)
        .put("confirmed", true);
  }

  private static ObjectNode withAnswers(ObjectNode request, ObjectNode... answers) {
    ObjectNode copy = request.deepCopy();
    ArrayNode resolutions = copy.putArray("resolutions");
    for (ObjectNode answer : answers) {
      resolutions.add(answer);
    }
    return copy;
  }

  private static JsonNode withoutSavedValues(JsonNode result) {
    ObjectNode copy = result.deepCopy();
    copy.remove("applied");
    copy.get("newTransactions").forEach(item -> ((ObjectNode) item).remove("uuid"));
    return copy;
  }

  private Family newFamily(CustomUuid owner) {
    String uuid =
        familyService
            .createFamily(owner, CreateFamilyRequest.builder().name("테스트 가족").build())
            .getUuid();
    return familyRepository.findByUuid(CustomUuid.from(uuid)).orElseThrow();
  }

  private Category defaultCategory() {
    return categoryRepository
        .getDefaultCategoryByFamily(family.getUuid(), CategoryType.EXPENSE)
        .orElseThrow();
  }

  private Expense expense(String date, long amount, String description) {
    return fixtures
        .expenses
        .expense(family, food)
        .amount(BigDecimal.valueOf(amount))
        .date(LocalDateTime.parse(date))
        .description(description)
        .build();
  }

  private Map<String, Object> expenseRow(Expense expense) {
    return jdbcTemplate.queryForMap(
        "SELECT * FROM expenses WHERE uuid = ?", expense.getUuid().getValue());
  }

  private static RecurringExpenseSchedule schedule(int day, RecurringExpenseRecordMode mode) {
    return RecurringExpenseSchedule.create(day, null, null, mode);
  }

  private void insertCard(String number, LocalDate date) {
    jdbcTemplate.update(
        "INSERT INTO card_transactions (uuid, family_uuid, user_uuid, transaction_number,"
            + " card_company, transaction_date, amount, merchant, record_type, record_uuid,"
            + " created_record, other_reading, created_at)"
            + " VALUES (?, ?, ?, ?, 'lotte', ?, 4500, '예시카페', 'EXPENSE', ?, FALSE, FALSE, ?)",
        CustomUuid.generate().getValue(),
        family.getUuid().getValue(),
        userUuid.getValue(),
        number,
        date,
        CustomUuid.generate().getValue(),
        LocalDateTime.of(2020, 1, 1, 0, 0));
  }

  private int count(String table) {
    return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
  }
}
