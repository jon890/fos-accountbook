package com.bifos.accountbook.budgetitem.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.bifos.accountbook.budgetitem.application.dto.BudgetItemRequest;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.family.application.dto.CreateFamilyRequest;
import com.bifos.accountbook.family.application.service.FamilyService;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import com.bifos.accountbook.user.domain.repository.UserRepository;
import java.math.BigDecimal;
import java.util.List;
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

/**
 * 예산 항목의 삭제와 수정이 겹쳐도 지운 항목과 그 카테고리 묶음이 되살아나지 않는지 본다. H2 와 MySQL 테스트가 같은 시나리오를 물려받는다.
 *
 * <p>카테고리만 바꾸는 수정은 항목 행을 고치지 않아 항목 행의 잠금에 걸리지 않으므로 따로 본다.
 */
abstract class BudgetItemDeleteRaceScenarios {

  /** 겹친 쓰기가 잠금에 닿을 때까지 먼저 시작한 쓰기의 커밋을 미루는 시간. H2 의 기본 잠금 제한(1초)보다 짧다. */
  private static final long OVERLAP_MILLIS = 500;

  private static final String NAME = "용돈";
  private static final String NEW_NAME = "새 용돈";
  private static final BigDecimal LIMIT = new BigDecimal("1000");
  private static final BigDecimal NEW_LIMIT = new BigDecimal("2000");

  @Autowired private UserRepository userRepository;
  @Autowired private FamilyService familyService;
  @Autowired private CategoryRepository categoryRepository;
  @Autowired private BudgetItemService budgetItemService;
  @Autowired private TransactionTemplate transactionTemplate;
  @Autowired private JdbcTemplate jdbcTemplate;

  private CustomUuid ownerUuid;
  private CustomUuid familyUuid;
  private CustomUuid newCategory;
  private CustomUuid item;

  @BeforeEach
  void setUpItem() {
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
    CustomUuid category = newCategory();
    newCategory = newCategory();
    item =
        CustomUuid.from(
            budgetItemService
                .createBudgetItem(ownerUuid, familyUuid, request(NAME, LIMIT, category))
                .getUuid());
  }

  @Test
  @DisplayName("예산 항목 수정이 먼저 시작한 삭제와 겹치면 BUDGET_ITEM_NOT_FOUND 로 거절하고 항목이 되살아나지 않는다")
  void updateDuringDelete() throws Exception {
    Throwable failure = overlap(this::delete, () -> update(NEW_NAME, NEW_LIMIT));

    assertItemDeleted();
    assertNotFound(failure);
  }

  @Test
  @DisplayName("예산 항목의 카테고리만 바꾸는 수정이 먼저 시작한 삭제와 겹치면 거절하고 지운 항목에 묶음을 남기지 않는다")
  void updateCategoriesDuringDelete() throws Exception {
    Throwable failure = overlap(this::delete, () -> update(NAME, LIMIT));

    assertItemDeleted();
    assertNotFound(failure);
  }

  @Test
  @DisplayName("예산 항목 삭제가 먼저 시작한 수정과 겹쳐도 항목과 카테고리 묶음을 지운다")
  void deleteDuringUpdate() throws Exception {
    assertThat(overlap(() -> update(NEW_NAME, NEW_LIMIT), this::delete)).isNull();

    assertItemDeleted();
  }

  @Test
  @DisplayName("예산 항목 삭제가 먼저 시작한 카테고리만 바꾸는 수정과 겹쳐도 새 묶음까지 지운다")
  void deleteDuringCategoriesUpdate() throws Exception {
    assertThat(overlap(() -> update(NAME, LIMIT), this::delete)).isNull();

    assertItemDeleted();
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

  private void update(String name, BigDecimal limit) {
    budgetItemService.updateBudgetItem(
        ownerUuid, familyUuid, item, request(name, limit, newCategory));
  }

  private void delete() {
    budgetItemService.deleteBudgetItem(ownerUuid, familyUuid, item);
  }

  private void assertItemDeleted() {
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT status FROM budget_items WHERE uuid = ?", String.class, item.getValue()))
        .as("항목 상태")
        .isEqualTo("DELETED");
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM budget_item_categories WHERE budget_item_uuid = ?",
                Integer.class,
                item.getValue()))
        .as("남은 카테고리 묶음")
        .isZero();
  }

  private static void assertNotFound(Throwable failure) {
    assertThat(failure)
        .isInstanceOfSatisfying(
            BusinessException.class,
            e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.BUDGET_ITEM_NOT_FOUND));
  }

  private CustomUuid newCategory() {
    return categoryRepository
        .save(
            Category.builder()
                .familyUuid(familyUuid)
                .name("경합-" + UUID.randomUUID())
                .type(CategoryType.EXPENSE)
                .build())
        .getUuid();
  }

  private static BudgetItemRequest request(String name, BigDecimal limit, CustomUuid category) {
    return new BudgetItemRequest(name, limit, List.of(category.getValue()));
  }
}
