package com.bifos.accountbook.shared.utils;

import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 지금 트랜잭션에서 감사 시각(만든 시각, 수정 시각)으로 쓸 시각을 묶어 둔다 (ADR-B31).
 *
 * <p>가족 행을 잠근 지출 쓰기가 정한 시각 하나를 지출의 감사 시각과 고치기 전 값의 바꾼 시각에 함께 쓰려는 것이다. 트랜잭션이 끝나면 풀린다. 묶인 시각이 없으면 감사
 * 시각 공급자는 Clock 빈의 지금 시각을 쓴다.
 */
public final class AuditTime {

  private static final Object KEY = AuditTime.class;

  private AuditTime() {}

  /** 지금 트랜잭션에 묶인 시각. */
  public static Optional<LocalDateTime> current() {
    return Optional.ofNullable((LocalDateTime) TransactionSynchronizationManager.getResource(KEY));
  }

  /** 지금 트랜잭션에 시각을 묶는다. 이미 묶였으면 바꾼다. 트랜잭션 동기화가 없으면 실패한다. */
  public static void bind(LocalDateTime time) {
    if (!TransactionSynchronizationManager.isSynchronizationActive()) {
      throw new IllegalStateException("감사 시각은 트랜잭션 안에서만 묶는다");
    }
    if (TransactionSynchronizationManager.hasResource(KEY)) {
      TransactionSynchronizationManager.unbindResource(KEY);
    } else {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
              TransactionSynchronizationManager.unbindResourceIfPossible(KEY);
            }
          });
    }
    TransactionSynchronizationManager.bindResource(KEY, time);
  }
}
