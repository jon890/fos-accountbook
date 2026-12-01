package com.bifos.accountbook.family.application.service;

import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.family.domain.value.ExpenseHistoryCutoff;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.utils.AuditTime;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 가족별 지출 이력 시각을 정한다 (ADR-B31).
 *
 * <p>지출 쓰기와 시각 당시 합계 조회는 가족 행을 먼저 잠그고 커밋까지 쥔다. 쓰기는 Clock 의 지금 시각과 상한의 다음 밀리초 가운데 큰 값을 쓰고, 상한을 그
 * 시각으로 올린다. 그래서 조회가 확정한 기준 시각에 뒤따르는 쓰기가 끼어들지 못한다. 시각은 DB 칸과 같은 밀리초 단위다.
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class ExpenseHistoryClock {

  /** DB 의 DATETIME(3) 에서 표현할 수 있는 다음 시각까지의 간격. */
  private static final long TICK_MILLIS = 1;

  private final FamilyRepository familyRepository;
  private final Clock clock;

  /**
   * 지출 쓰기의 시각을 정해 지금 트랜잭션의 감사 시각으로 묶고 돌려준다. 같은 트랜잭션에서 같은 가족으로 다시 부르면 처음 정한 시각을 돌려준다.
   *
   * @throws BusinessException 가족이 없으면 FAMILY_NOT_FOUND
   */
  public LocalDateTime beginWrite(CustomUuid familyUuid) {
    ExpenseHistoryCutoff cutoff = lock(familyUuid);
    Object key = writeKey(familyUuid);
    LocalDateTime bound = (LocalDateTime) TransactionSynchronizationManager.getResource(key);
    if (bound != null) {
      AuditTime.bind(bound);
      return bound;
    }
    LocalDateTime now = now();
    LocalDateTime writeAt =
        cutoff.value() == null || now.isAfter(cutoff.value())
            ? now
            : cutoff.value().plus(TICK_MILLIS, ChronoUnit.MILLIS);
    familyRepository.advanceExpenseHistoryCutoff(familyUuid, writeAt);
    AuditTime.bind(writeAt);
    TransactionSynchronizationManager.bindResource(key, writeAt);
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCompletion(int status) {
            TransactionSynchronizationManager.unbindResourceIfPossible(key);
          }
        });
    return writeAt;
  }

  private static Object writeKey(CustomUuid familyUuid) {
    return ExpenseHistoryClock.class.getName() + ":" + familyUuid.getValue();
  }

  /**
   * 시각 당시 합계 조회가 가족을 잠그고 기준 시각의 상한(Clock 의 지금 시각과 상한 가운데 큰 값)을 받는다.
   *
   * @throws BusinessException 가족이 없으면 FAMILY_NOT_FOUND
   */
  public LocalDateTime lockForRead(CustomUuid familyUuid) {
    ExpenseHistoryCutoff cutoff = lock(familyUuid);
    LocalDateTime now = now();
    return cutoff.value() != null && cutoff.value().isAfter(now) ? cutoff.value() : now;
  }

  /** 조회가 확정한 기준 시각으로 상한을 올린다. 지금 상한보다 이르면 그대로 둔다. */
  public void confirmRead(CustomUuid familyUuid, LocalDateTime at) {
    familyRepository.advanceExpenseHistoryCutoff(familyUuid, at);
  }

  /** Clock 의 지금 시각을 DB 와 같은 밀리초 단위로 내린 값. */
  public LocalDateTime now() {
    return LocalDateTime.now(clock).truncatedTo(ChronoUnit.MILLIS);
  }

  private ExpenseHistoryCutoff lock(CustomUuid familyUuid) {
    return familyRepository
        .lockExpenseHistoryCutoff(familyUuid)
        .orElseThrow(
            () ->
                new BusinessException(ErrorCode.FAMILY_NOT_FOUND)
                    .addParameter("familyUuid", familyUuid.getValue()));
  }
}
