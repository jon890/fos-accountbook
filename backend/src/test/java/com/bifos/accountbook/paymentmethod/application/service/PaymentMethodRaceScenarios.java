package com.bifos.accountbook.paymentmethod.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.expense.application.dto.CreateExpenseRequest;
import com.bifos.accountbook.expense.application.service.ExpenseService;
import com.bifos.accountbook.family.application.dto.CreateFamilyRequest;
import com.bifos.accountbook.family.application.service.FamilyService;
import com.bifos.accountbook.paymentmethod.application.dto.AddPaymentMethodResponse;
import com.bifos.accountbook.paymentmethod.application.dto.PaymentMethodRequest;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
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

/** 결제수단의 동시 추가와, 삭제와 겹친 지출 등록을 본다. H2 와 MySQL 테스트가 같은 시나리오를 물려받는다. */
abstract class PaymentMethodRaceScenarios {

  /** 연결 풀 크기의 절반보다 작게 둔다. */
  private static final int THREADS = 4;

  /** 겹친 쓰기가 잠금에 닿을 때까지 삭제 커밋을 미루는 시간. H2 의 기본 잠금 제한(1초)보다 짧다. */
  private static final long OVERLAP_MILLIS = 500;

  @Autowired private UserRepository userRepository;
  @Autowired private FamilyService familyService;
  @Autowired private CategoryRepository categoryRepository;
  @Autowired private ExpenseService expenseService;
  @Autowired private PaymentMethodService paymentMethodService;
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
  @DisplayName("같은 이름을 동시에 추가하면 하나만 생기고 모두 같은 결제수단을 받는다")
  void addsSameNameOnce() throws Exception {
    List<AddPaymentMethodResponse> responses =
        runTogether(
            List.of(
                () -> add(familyUuid, "생활비 Card"),
                () -> add(familyUuid, "생활비 card"),
                () -> add(familyUuid, " 생활비  CARD "),
                () -> add(familyUuid, "생활비 Card")));

    assertThat(responses).extracting(AddPaymentMethodResponse::getUuid).containsOnly(only());
    assertThat(responses).filteredOn(AddPaymentMethodResponse::isCreated).hasSize(1);
  }

  @RepeatedTest(5)
  @DisplayName("삭제한 이름을 동시에 다시 추가하면 그 결제수단 하나만 되살아난다")
  void restoresSameNameOnce() throws Exception {
    String deleted = add(familyUuid, "생활비 카드").getUuid();
    paymentMethodService.deletePaymentMethod(ownerUuid, familyUuid, CustomUuid.from(deleted));

    List<Callable<AddPaymentMethodResponse>> adds = new ArrayList<>();
    for (int i = 0; i < THREADS; i++) {
      adds.add(() -> add(familyUuid, "생활비 카드"));
    }
    List<AddPaymentMethodResponse> responses = runTogether(adds);

    assertThat(only()).isEqualTo(deleted);
    assertThat(responses).extracting(AddPaymentMethodResponse::getUuid).containsOnly(deleted);
    assertThat(responses).noneMatch(AddPaymentMethodResponse::isCreated);
  }

  @RepeatedTest(10)
  @DisplayName("서로 다른 가족이 첫 결제수단을 동시에 추가해도 교착 없이 모두 저장된다")
  void differentFamiliesDoNotDeadlock() throws Exception {
    List<Callable<AddPaymentMethodResponse>> adds = new ArrayList<>();
    for (int i = 0; i < THREADS; i++) {
      CustomUuid family = newFamily();
      adds.add(() -> add(family, "생활비 카드"));
    }

    assertThat(runTogether(adds)).allMatch(AddPaymentMethodResponse::isCreated);
  }

  @Test
  @DisplayName("지출 등록이 결제수단 삭제와 겹치면 먼저 커밋한 삭제를 따라 PM001 로 거절하고 지출을 남기지 않는다")
  void expenseWaitsForDelete() throws Exception {
    CustomUuid card = CustomUuid.from(add(familyUuid, "생활비 카드").getUuid());

    Throwable failure;
    try (var executor = Executors.newSingleThreadExecutor()) {
      Future<Throwable> pending =
          transactionTemplate.execute(
              tx -> {
                paymentMethodService.deletePaymentMethod(ownerUuid, familyUuid, card);
                Future<Throwable> future =
                    executor.submit(() -> catchThrowable(() -> registerExpense(card)));
                assertThat(catchThrowable(() -> future.get(OVERLAP_MILLIS, TimeUnit.MILLISECONDS)))
                    .as("지출 등록이 삭제의 잠금을 기다린다")
                    .isInstanceOf(TimeoutException.class);
                return future;
              });
      failure = pending.get(10, TimeUnit.SECONDS);
    }

    assertThat(failure)
        .isInstanceOfSatisfying(
            BusinessException.class,
            e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PAYMENT_METHOD_NOT_FOUND));
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM expenses WHERE family_uuid = ?",
                Integer.class,
                familyUuid.getValue()))
        .isZero();
  }

  private AddPaymentMethodResponse add(CustomUuid family, String name) {
    return paymentMethodService.addPaymentMethod(ownerUuid, family, new PaymentMethodRequest(name));
  }

  /** 가족의 결제수단 행이 활성인 것 하나뿐인지 보고 그 UUID 를 준다. */
  private String only() {
    List<String> rows =
        jdbcTemplate.queryForList(
            "SELECT CONCAT(uuid, ' ', status) FROM payment_methods WHERE family_uuid = ?",
            String.class,
            familyUuid.getValue());
    assertThat(rows).singleElement().asString().endsWith(" ACTIVE");
    return rows.getFirst().split(" ")[0];
  }

  private void registerExpense(CustomUuid paymentMethodUuid) {
    String category =
        categoryRepository
            .getDefaultCategoryByFamily(familyUuid, CategoryType.EXPENSE)
            .orElseThrow()
            .getUuid()
            .getValue();
    expenseService.createExpense(
        ownerUuid,
        familyUuid,
        CreateExpenseRequest.builder()
            .categoryUuid(category)
            .amount(new BigDecimal("1000"))
            .date(LocalDateTime.of(2026, 11, 5, 12, 0))
            .paymentMethodUuid(paymentMethodUuid.getValue())
            .build());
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
