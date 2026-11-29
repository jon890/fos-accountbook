package com.bifos.accountbook.recurring.application.service;

import com.bifos.accountbook.recurring.domain.repository.RecurringIncomeRepository;
import com.bifos.accountbook.recurring.domain.repository.RecurringIncomeRepository.ActiveKey;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 한국 시간 매일 새벽 1시와 서버 기동 직후 반복 수입을 기록한다. 설정마다 별도 트랜잭션으로 처리하므로 한 건의 실패가 나머지를 막지 않는다. 롤백된 건은 같은 달의 다음
 * 실행에서 다시 시도한다.
 *
 * <p>{@code recurring-income.scheduler.enabled} 를 끄면 두 진입점이 모두 멈춘다. 자동 기록에 문제가 있을 때 새 백엔드를 그대로 두고 이
 * 값만 끈다.
 */
@Slf4j
@Component
public class RecurringIncomeScheduler {

  private final RecurringIncomeRepository recurringIncomeRepository;
  private final RecurringIncomeGenerator generator;
  private final boolean enabled;

  public RecurringIncomeScheduler(
      RecurringIncomeRepository recurringIncomeRepository,
      RecurringIncomeGenerator generator,
      @Value("${recurring-income.scheduler.enabled:true}") boolean enabled) {
    this.recurringIncomeRepository = recurringIncomeRepository;
    this.generator = generator;
    this.enabled = enabled;
  }

  @Scheduled(cron = "0 0 1 * * ?", zone = "Asia/Seoul")
  public void runDaily() {
    if (enabled) {
      runOnce();
    }
  }

  @EventListener(ApplicationReadyEvent.class)
  public void runAfterStartup() {
    if (enabled) {
      runOnce();
    }
  }

  /** 스위치를 보지 않고 한 번 실행한다. 어떤 예외도 밖으로 던지지 않아 기동을 실패시키지 않는다. 기록한 건수를 돌려준다. */
  public int runOnce() {
    List<ActiveKey> candidates;
    try {
      candidates = recurringIncomeRepository.findAllActiveKeys();
    } catch (RuntimeException error) {
      log.error("Failed to load recurring income candidates: error={}", error.getClass().getName());
      return 0;
    }
    int recorded = 0;
    for (ActiveKey key : candidates) {
      try {
        if (generator.generate(key.familyUuid(), key.uuid())) {
          recorded++;
        }
      } catch (RuntimeException error) {
        // 이름과 금액은 남기지 않는다
        log.warn(
            "Failed to record recurring income: recurringIncomeUuid={}, error={}",
            key.uuid().getValue(),
            error.getClass().getName());
      }
    }
    log.info(
        "Recurring income run completed: candidates={}, recorded={}", candidates.size(), recorded);
    return recorded;
  }
}
