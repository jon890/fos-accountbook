package com.bifos.accountbook.cardimport.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.bifos.accountbook.cardimport.application.dto.CardTransactionLine;
import com.bifos.accountbook.cardimport.application.dto.CardTransactionsResponse;
import com.bifos.accountbook.cardimport.application.dto.PreviewCardTransactionsRequest;
import com.bifos.accountbook.cardimport.application.dto.RegisterCardTransactionsRequest;
import com.bifos.accountbook.cardimport.application.dto.RegisterCardTransactionsRequest.ResolutionRequest;
import com.bifos.accountbook.category.application.dto.CreateCategoryRequest;
import com.bifos.accountbook.category.application.service.CategoryService;
import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.expense.application.dto.CreateExpenseRequest;
import com.bifos.accountbook.expense.application.service.ExpenseService;
import com.bifos.accountbook.family.application.dto.CreateFamilyRequest;
import com.bifos.accountbook.family.application.service.FamilyService;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import com.bifos.accountbook.user.domain.repository.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** 카드 거래의 동시 등록과, 지출 등록이나 카테고리 삭제와 겹친 등록을 본다. H2 와 MySQL 테스트가 같은 시나리오를 물려받는다. */
abstract class CardTransactionRaceScenarios {

  /** 연결 풀 크기의 절반보다 작게 둔다. */
  private static final int THREADS = 4;

  /** 겹친 쓰기가 잠금에 닿을 때까지 앞선 커밋을 미루는 시간. H2 의 기본 잠금 제한(1초)보다 짧다. */
  private static final long OVERLAP_MILLIS = 500;

  private static final String DATE = "2026-11-05";

  @Autowired private UserRepository userRepository;
  @Autowired private FamilyService familyService;
  @Autowired private CategoryRepository categoryRepository;
  @Autowired private CategoryService categoryService;
  @Autowired private ExpenseService expenseService;
  @Autowired private CardTransactionService cardTransactionService;
  @Autowired private TransactionTemplate transactionTemplate;
  @Autowired protected JdbcTemplate jdbcTemplate;

  protected final List<CustomUuid> families = new ArrayList<>();
  private CustomUuid ownerUuid;
  private CustomUuid familyUuid;

  @BeforeEach
  void setUpFamily() {
    families.clear();
    String unique = UUID.randomUUID().toString();
    ownerUuid =
        userRepository
            .save(
                User.builder()
                    .name("경합")
                    .email(unique + "@example.com")
                    .provider("google")
                    .providerId(unique)
                    .build())
            .getUuid();
    familyUuid = newFamily();
  }

  @RepeatedTest(5)
  @DisplayName("같은 묶음을 동시에 등록하면 한 번만 저장되고 나머지는 모두 이미 있음으로 받는다")
  void registersSameBatchOnce() throws Exception {
    List<Callable<CardTransactionsResponse>> tasks = new ArrayList<>();
    for (int i = 0; i < THREADS; i++) {
      tasks.add(() -> register(familyUuid, batch(null)));
    }

    List<CardTransactionsResponse> responses = runTogether(tasks);

    assertThat(responses).filteredOn(response -> response.newTransactions().size() == 2).hasSize(1);
    assertThat(responses)
        .filteredOn(response -> response.alreadyRegistered().size() == 2)
        .hasSize(THREADS - 1);
    assertThat(count("expenses")).isEqualTo(2);
    assertThat(count("card_transactions")).isEqualTo(2);
    assertThat(count("payment_methods")).isEqualTo(1);
  }

  @RepeatedTest(5)
  @DisplayName("같은 취소를 동시에 끝내도 한 행만 남고 모두 처리됨으로 받는다")
  void closesSameCancellationOnce() throws Exception {
    CustomUuid expense = registerExpense();
    CardTransactionLine cancellation = line(1, "cancellation", 1000).build();
    String number =
        cardTransactionService
            .preview(
                ownerUuid,
                familyUuid,
                new PreviewCardTransactionsRequest("lotte", List.of(cancellation)))
            .cancellations()
            .getFirst()
            .transactionNumber();
    ResolutionRequest close =
        new ResolutionRequest(number, "close", "expense", expense.getValue(), true);
    List<Callable<CardTransactionsResponse>> tasks = new ArrayList<>();
    for (int i = 0; i < THREADS; i++) {
      tasks.add(
          () ->
              cardTransactionService.register(
                  ownerUuid,
                  familyUuid,
                  new RegisterCardTransactionsRequest(
                      "lotte", List.of(cancellation), List.of(close))));
    }

    assertThat(runTogether(tasks))
        .allSatisfy(
            response ->
                assertThat(response.cancellations().getFirst().status())
                    .isEqualTo("already_handled"));
    assertThat(count("card_cancellations")).isEqualTo(1);
  }

  @RepeatedTest(5)
  @DisplayName("서로 다른 가족이 첫 거래를 동시에 가져와도 교착 없이 모두 저장된다")
  void differentFamiliesDoNotDeadlock() throws Exception {
    List<Callable<CardTransactionsResponse>> tasks = new ArrayList<>();
    for (int i = 0; i < THREADS; i++) {
      CustomUuid family = newFamily();
      tasks.add(() -> register(family, batch(null)));
    }

    assertThat(runTogether(tasks)).allMatch(response -> response.newTransactions().size() == 2);
  }

  @Test
  @DisplayName("지출 등록이 커밋하기 전에 시작한 가져오기는 기다렸다가 그 지출에 연결한다")
  void linksExpenseCommittedMeanwhile() throws Exception {
    CardTransactionsResponse response = registerWhile(this::registerExpense, null);

    assertThat(response.alreadyRegistered())
        .singleElement()
        .satisfies(item -> assertThat(item.matchedBy()).isEqualTo("linked"));
    assertThat(response.newTransactions()).hasSize(1);
    assertThat(count("expenses")).isEqualTo(2);
  }

  @Test
  @DisplayName("고른 카테고리의 삭제와 겹치면 기다렸다가 기본 지출 카테고리로 저장한다")
  void usesDefaultCategoryWhenDeletedMeanwhile() throws Exception {
    CustomUuid category =
        CustomUuid.from(
            categoryService
                .createCategory(
                    ownerUuid,
                    familyUuid,
                    new CreateCategoryRequest("경합", null, null, null, CategoryType.EXPENSE))
                .getUuid());
    // 삭제가 커밋되기 전의 목록을 캐시에 둔다
    categoryService.getFamilyCategoriesEntity(familyUuid);

    CardTransactionsResponse response =
        registerWhile(
            () -> {
              categoryService.deleteCategory(ownerUuid, familyUuid, category.getValue());
              return category;
            },
            category);

    assertThat(response.newTransactions())
        .hasSize(2)
        .allMatch(CardTransactionsResponse.NewTransaction::categoryDefaulted);
    assertThat(
            jdbcTemplate.queryForList(
                "SELECT DISTINCT category_uuid FROM expenses WHERE family_uuid = ?",
                String.class,
                familyUuid.getValue()))
        .containsExactly(defaultCategory());
  }

  /** 앞선 쓰기를 커밋하기 전에 다른 스레드에서 가져오기를 시작한다. */
  private CardTransactionsResponse registerWhile(
      Callable<CustomUuid> write, CustomUuid categoryUuid) throws Exception {
    try (var executor = Executors.newSingleThreadExecutor()) {
      Future<CardTransactionsResponse> pending =
          transactionTemplate.execute(
              tx -> {
                call(write);
                Future<CardTransactionsResponse> future =
                    executor.submit(() -> register(familyUuid, batch(categoryUuid)));
                assertThat(catchThrowable(() -> future.get(OVERLAP_MILLIS, TimeUnit.MILLISECONDS)))
                    .as("가져오기가 앞선 쓰기의 가족 잠금을 기다린다")
                    .isInstanceOf(TimeoutException.class);
                return future;
              });
      return pending.get(10, TimeUnit.SECONDS);
    }
  }

  private static void call(Callable<CustomUuid> write) {
    try {
      write.call();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }

  private CardTransactionsResponse register(CustomUuid family, List<CardTransactionLine> lines) {
    return cardTransactionService.register(
        ownerUuid, family, new RegisterCardTransactionsRequest("lotte", lines, null));
  }

  /** 승인번호가 있는 것과 없는 것을 한 건씩 담는다. */
  private static List<CardTransactionLine> batch(CustomUuid categoryUuid) {
    String category = categoryUuid == null ? null : categoryUuid.getValue();
    return List.of(
        line(1, "purchase", 1000)
            .approvalNumber("11112222")
            .categoryUuid(category)
            .paymentMethodName("생활비 카드")
            .build(),
        line(2, "purchase", 2000).categoryUuid(category).build());
  }

  private static CardTransactionLine.CardTransactionLineBuilder line(
      int rowIndex, String kind, long amount) {
    return CardTransactionLine.builder()
        .rowIndex(BigDecimal.valueOf(rowIndex))
        .kind(kind)
        .date(DATE)
        .amount(BigDecimal.valueOf(amount))
        .merchant("예시카페");
  }

  private CustomUuid registerExpense() {
    return CustomUuid.from(
        expenseService
            .createExpense(
                ownerUuid,
                familyUuid,
                CreateExpenseRequest.builder()
                    .categoryUuid(defaultCategory())
                    .amount(new BigDecimal("1000"))
                    .description("예시카페")
                    .date(LocalDateTime.of(2026, 11, 5, 9, 0))
                    .build())
            .getUuid());
  }

  private String defaultCategory() {
    return categoryRepository
        .getDefaultCategoryByFamily(familyUuid, CategoryType.EXPENSE)
        .orElseThrow()
        .getUuid()
        .getValue();
  }

  private int count(String table) {
    return jdbcTemplate.queryForObject(
        "SELECT COUNT(*) FROM " + table + " WHERE family_uuid = ?",
        Integer.class,
        familyUuid.getValue());
  }

  private CustomUuid newFamily() {
    CustomUuid family =
        CustomUuid.from(
            familyService
                .createFamily(ownerUuid, CreateFamilyRequest.builder().name("경합 가족").build())
                .getUuid());
    families.add(family);
    return family;
  }

  /** 한꺼번에 시작해 모두 끝날 때까지 기다린다. 하나라도 실패하면 그 예외를 던진다. */
  private static <T> List<T> runTogether(List<Callable<T>> tasks) throws Exception {
    CyclicBarrier start = new CyclicBarrier(tasks.size());
    List<T> results = new ArrayList<>();
    try (var executor = Executors.newFixedThreadPool(tasks.size())) {
      List<Future<T>> futures = new ArrayList<>();
      for (Callable<T> task : tasks) {
        futures.add(
            executor.submit(
                () -> {
                  start.await(10, TimeUnit.SECONDS);
                  return task.call();
                }));
      }
      for (Future<T> future : futures) {
        results.add(future.get(30, TimeUnit.SECONDS));
      }
    }
    return results;
  }
}
