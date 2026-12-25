package com.bifos.accountbook.income.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.dashboard.application.service.DashboardService;
import com.bifos.accountbook.family.application.dto.CreateFamilyRequest;
import com.bifos.accountbook.family.application.service.FamilyService;
import com.bifos.accountbook.income.application.dto.CreateIncomeRequest;
import com.bifos.accountbook.income.application.dto.UpdateIncomeRequest;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import com.bifos.accountbook.user.domain.repository.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/** 수입의 삭제와 수정이 겹쳐도 지운 수입이 되살아나 월 합계에 다시 들어가지 않는지 본다. H2 와 MySQL 테스트가 같은 시나리오를 물려받는다. */
abstract class IncomeDeleteRaceScenarios {

  /** 겹친 쓰기가 잠금에 닿을 때까지 먼저 시작한 쓰기의 커밋을 미루는 시간. H2 의 기본 잠금 제한(1초)보다 짧다. */
  private static final long OVERLAP_MILLIS = 500;

  @Autowired private UserRepository userRepository;
  @Autowired private FamilyService familyService;
  @Autowired private CategoryRepository categoryRepository;
  @Autowired private IncomeService incomeService;
  @Autowired private DashboardService dashboardService;
  @Autowired private TransactionTemplate transactionTemplate;
  @Autowired private JdbcTemplate jdbcTemplate;

  private CustomUuid ownerUuid;
  private CustomUuid familyUuid;
  private CustomUuid income;

  @BeforeEach
  void setUpIncome() {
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
    familyUuid =
        CustomUuid.from(
            familyService
                .createFamily(ownerUuid, CreateFamilyRequest.builder().name("경합 가족").build())
                .getUuid());
    CustomUuid category =
        categoryRepository
            .getDefaultCategoryByFamily(familyUuid, CategoryType.INCOME)
            .orElseThrow()
            .getUuid();
    income =
        CustomUuid.from(
            incomeService
                .createIncome(
                    ownerUuid,
                    familyUuid,
                    CreateIncomeRequest.builder()
                        .categoryUuid(category.getValue())
                        .amount(new BigDecimal("1000"))
                        .description("용돈")
                        .date(LocalDateTime.of(2026, 11, 5, 12, 0))
                        .build())
                .getUuid());
  }

  @Test
  @DisplayName("수입 수정이 먼저 시작한 삭제와 겹치면 INCOME_NOT_FOUND 로 거절하고 지운 수입이 월 합계에 돌아오지 않는다")
  void updateDuringDelete() throws Exception {
    Throwable failure = overlap(this::delete, this::update);

    assertIncomeDeleted();
    assertThat(failure)
        .isInstanceOfSatisfying(
            BusinessException.class,
            e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INCOME_NOT_FOUND));
  }

  @Test
  @DisplayName("수입 삭제가 먼저 시작한 수정과 겹쳐도 수입을 지우고 월 합계에서 뺀다")
  void deleteDuringUpdate() throws Exception {
    assertThat(overlap(this::update, this::delete)).isNull();

    assertIncomeDeleted();
  }

  /** first 가 커밋하기 전에 다른 스레드에서 second 를 시작한다. second 가 던진 예외를 돌려주고, 성공했으면 null 이다. */
  private Throwable overlap(Runnable first, ThrowingCallable second) throws Exception {
    try (var executor = Executors.newSingleThreadExecutor()) {
      Future<Throwable> pending =
          transactionTemplate.execute(
              tx -> {
                first.run();
                Future<Throwable> future = executor.submit(() -> catchThrowable(second));
                waitForOverlap(future);
                return future;
              });
      return pending.get(10, TimeUnit.SECONDS);
    }
  }

  private static void waitForOverlap(Future<Throwable> future) {
    try {
      future.get(OVERLAP_MILLIS, TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      // 뒤의 쓰기가 앞의 잠금을 기다린다
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(e);
    } catch (ExecutionException e) {
      throw new IllegalStateException(e);
    }
  }

  private void update() {
    incomeService.updateIncome(
        ownerUuid,
        familyUuid,
        income,
        UpdateIncomeRequest.builder().amount(new BigDecimal("2000")).build());
  }

  private void delete() {
    incomeService.deleteIncome(ownerUuid, familyUuid, income);
  }

  private void assertIncomeDeleted() {
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT status FROM incomes WHERE uuid = ?", String.class, income.getValue()))
        .as("수입 상태")
        .isEqualTo("DELETED");
    assertThat(dashboardService.getMonthlyStats(ownerUuid, familyUuid, 2026, 11).getMonthlyIncome())
        .as("11월 수입 합계")
        .isEqualByComparingTo("0");
  }
}
