package com.bifos.accountbook.recurring.application.service;

import com.bifos.accountbook.recurring.application.event.RecurringExpenseCreatedEvent;
import com.bifos.accountbook.recurring.domain.repository.RecurringExpenseRepository;
import com.bifos.accountbook.recurring.domain.repository.RecurringExpenseRepository.ActiveKey;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 한국 시간 매일 새벽 1시와 서버 기동 직후 반복 지출을 자동 기록하고(ADR-B12), 이어서 납부 예정 알림을 보낸다(ADR-B08). 기록은 설정마다, 알림은 가족마다
 * 별도 트랜잭션이라 한 건의 실패가 나머지를 막지 않는다.
 *
 * <p>적용 시작일이 없는 설정은 예정일 당일만 기록하므로 새벽 1시에만 처리한다. {@code recurring-expense.scheduler.enabled} 는 자동
 * 기록을, {@code recurring-expense.due-notice.enabled} 는 예정 알림을 두 진입점에서 모두 멈춘다.
 */
@Slf4j
@Component
public class RecurringExpenseScheduler {

  private final RecurringExpenseRepository recurringExpenseRepository;
  private final RecurringExpenseGenerator recurringExpenseGenerator;
  private final RecurringExpenseDueNotifier dueNotifier;
  private final ApplicationEventPublisher eventPublisher;
  private final boolean enabled;
  private final boolean dueNoticeEnabled;

  public RecurringExpenseScheduler(
      RecurringExpenseRepository recurringExpenseRepository,
      RecurringExpenseGenerator recurringExpenseGenerator,
      RecurringExpenseDueNotifier dueNotifier,
      ApplicationEventPublisher eventPublisher,
      @Value("${recurring-expense.scheduler.enabled:true}") boolean enabled,
      @Value("${recurring-expense.due-notice.enabled:true}") boolean dueNoticeEnabled) {
    this.recurringExpenseRepository = recurringExpenseRepository;
    this.recurringExpenseGenerator = recurringExpenseGenerator;
    this.dueNotifier = dueNotifier;
    this.eventPublisher = eventPublisher;
    this.enabled = enabled;
    this.dueNoticeEnabled = dueNoticeEnabled;
  }

  @Scheduled(cron = "0 0 1 * * ?", zone = "Asia/Seoul")
  public void runDaily() {
    if (enabled) {
      generateRecurringExpenses();
    }
    if (dueNoticeEnabled) {
      sendDueNotices();
    }
  }

  @EventListener(ApplicationReadyEvent.class)
  public void runAfterStartup() {
    if (enabled) {
      catchUpRecurringExpenses();
    }
    if (dueNoticeEnabled) {
      sendDueNotices();
    }
  }

  /** 스위치를 보지 않고 모든 활성 설정을 한 번 실행한다. */
  public void generateRecurringExpenses() {
    generateAll(recurringExpenseRepository::findAllActiveKeys);
  }

  /** 스위치를 보지 않고 놓친 날을 보충하는 설정만 한 번 실행한다. */
  public void catchUpRecurringExpenses() {
    generateAll(recurringExpenseRepository::findActiveKeysWithEffectiveFrom);
  }

  /**
   * 스위치를 보지 않고 모든 가족의 납부 예정 알림을 한 번 처리한다. 알릴 설정에는 적용 시작일이 늘 있어 그런 설정이 있는 가족만 본다. 어떤 예외도 밖으로 던지지
   * 않는다.
   */
  public void sendDueNotices() {
    List<CustomUuid> families;
    try {
      families =
          recurringExpenseRepository.findActiveKeysWithEffectiveFrom().stream()
              .map(ActiveKey::familyUuid)
              .distinct()
              .toList();
    } catch (RuntimeException error) {
      log.error("Failed to load recurring expense due notice candidates", error);
      return;
    }

    int notified = 0;
    for (CustomUuid familyUuid : families) {
      try {
        if (dueNotifier.notifyFamily(familyUuid)) {
          notified++;
        }
      } catch (RuntimeException error) {
        log.warn(
            "Failed to record recurring expense due notice: familyUuid={}, error={}",
            familyUuid.getValue(),
            describe(error));
      }
    }
    log.info(
        "Recurring expense due notice run completed: families={}, notified={}",
        families.size(),
        notified);
  }

  /** 어떤 예외도 밖으로 던지지 않아 앱 기동을 실패시키지 않는다. */
  private void generateAll(Supplier<List<ActiveKey>> candidateLoader) {
    List<ActiveKey> candidates;
    try {
      candidates = candidateLoader.get();
    } catch (RuntimeException error) {
      log.error("Failed to load recurring expense candidates", error);
      return;
    }

    Map<CustomUuid, Integer> recordedByFamily = new LinkedHashMap<>();
    for (ActiveKey key : candidates) {
      try {
        if (recurringExpenseGenerator.generate(key.familyUuid(), key.uuid())) {
          recordedByFamily.merge(key.familyUuid(), 1, Integer::sum);
        }
      } catch (RuntimeException error) {
        log.warn(
            "Failed to record recurring expense: recurringUuid={}, error={}",
            key.uuid().getValue(),
            describe(error));
      }
    }

    recordedByFamily.forEach(this::publishCreated);
    log.info(
        "Recurring expense run completed: candidates={}, recorded={}",
        candidates.size(),
        recordedByFamily.values().stream().mapToInt(Integer::intValue).sum());
  }

  /** 메시지에는 설정 이름 같은 값이 섞일 수 있어 오류 코드나 원인의 종류만 남긴다. */
  private static String describe(RuntimeException error) {
    return error instanceof BusinessException business
        ? business.getErrorCode().getCode()
        : NestedExceptionUtils.getMostSpecificCause(error).getClass().getName();
  }

  private void publishCreated(CustomUuid familyUuid, int count) {
    try {
      eventPublisher.publishEvent(
          new RecurringExpenseCreatedEvent(familyUuid.getValue(), "반복 지출", count));
    } catch (RuntimeException error) {
      log.error("Failed to notify recurring expenses: familyUuid={}", familyUuid.getValue(), error);
    }
  }
}
