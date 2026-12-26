package com.bifos.accountbook.installment.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.bifos.accountbook.family.application.dto.CreateFamilyRequest;
import com.bifos.accountbook.family.application.service.FamilyService;
import com.bifos.accountbook.installment.application.dto.InstallmentRequest;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import com.bifos.accountbook.user.domain.repository.UserRepository;
import java.math.BigDecimal;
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

/** 할부의 수정과 삭제가 겹쳐도 지운 할부가 목록에 되살아나지 않는지 본다. H2 와 MySQL 테스트가 같은 시나리오를 물려받는다. */
abstract class InstallmentWriteRaceScenarios {

  /** 겹친 쓰기가 잠금에 닿을 때까지 먼저 시작한 쓰기의 커밋을 미루는 시간. H2 의 기본 잠금 제한(1초)보다 짧다. */
  private static final long OVERLAP_MILLIS = 500;

  @Autowired private UserRepository userRepository;
  @Autowired private FamilyService familyService;
  @Autowired private InstallmentService installmentService;
  @Autowired private TransactionTemplate transactionTemplate;
  @Autowired private JdbcTemplate jdbcTemplate;

  private CustomUuid ownerUuid;
  private CustomUuid familyUuid;
  private CustomUuid installment;

  @BeforeEach
  void setUpInstallment() {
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
    installment =
        CustomUuid.from(
            installmentService
                .createInstallment(ownerUuid, familyUuid, request("노트북", 1_200_000, "처음"))
                .getUuid());
  }

  @Test
  @DisplayName("할부 수정이 먼저 시작한 삭제와 겹치면 INSTALLMENT_NOT_FOUND 로 거절하고 지운 할부가 돌아오지 않는다")
  void updateDuringDelete() throws Exception {
    Throwable failure = overlap(this::delete, () -> update("새 노트북", 600_000, "수정"));

    assertInstallmentDeleted();
    assertThat(failure)
        .isInstanceOfSatisfying(
            BusinessException.class,
            e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INSTALLMENT_NOT_FOUND));
  }

  @Test
  @DisplayName("할부 삭제가 먼저 시작한 수정과 겹쳐도 할부를 지우고 목록에서 뺀다")
  void deleteDuringUpdate() throws Exception {
    assertThat(overlap(() -> update("새 노트북", 600_000, "수정"), this::delete)).isNull();

    assertInstallmentDeleted();
  }

  @Test
  @DisplayName("두 수정이 겹치면 나중에 커밋한 쪽의 값이 통째로 남는다")
  void updateDuringUpdate() throws Exception {
    // 뒤의 수정은 이름과 메모를 처음 값 그대로 보낸다. 바뀐 칸만 쓰면 앞의 수정과 섞인다
    assertThat(overlap(() -> update("새 노트북", 600_000, "수정"), () -> update("노트북", 2_400_000, "처음")))
        .isNull();

    assertThat(installmentService.getInstallments(ownerUuid, familyUuid))
        .singleElement()
        .satisfies(
            item -> {
              assertThat(item.getName()).isEqualTo("노트북");
              assertThat(item.getTotalAmount()).isEqualByComparingTo("2400000");
              assertThat(item.getMemo()).isEqualTo("처음");
            });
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

  private void update(String name, long totalAmount, String memo) {
    installmentService.updateInstallment(
        ownerUuid, familyUuid, installment, request(name, totalAmount, memo));
  }

  private void delete() {
    installmentService.deleteInstallment(ownerUuid, familyUuid, installment);
  }

  private static InstallmentRequest request(String name, long totalAmount, String memo) {
    return new InstallmentRequest(name, BigDecimal.valueOf(totalAmount), 12, "2026-11", memo);
  }

  private void assertInstallmentDeleted() {
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT status FROM installments WHERE uuid = ?",
                String.class,
                installment.getValue()))
        .as("할부 상태")
        .isEqualTo("DELETED");
    assertThat(installmentService.getInstallments(ownerUuid, familyUuid)).as("할부 목록").isEmpty();
  }
}
