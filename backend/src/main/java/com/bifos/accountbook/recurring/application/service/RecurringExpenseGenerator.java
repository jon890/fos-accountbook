package com.bifos.accountbook.recurring.application.service;

import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.recurring.domain.entity.RecurringExpense;
import com.bifos.accountbook.recurring.domain.repository.RecurringExpenseRepository;
import com.bifos.accountbook.shared.utils.BusinessTime;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 설정 하나를 한 트랜잭션에서 자동 기록한다. 첫 문장에서 가족 행을 잠그고, 잠그기 전에는 설정과 지출을 읽지 않는다. 먼저 읽으면 MySQL 의 반복 읽기에서 옛 값이
 * 남아, 잠금을 기다리는 동안 커밋된 수정, 종료, 카테고리 삭제를 놓친다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecurringExpenseGenerator {

  private final RecurringExpenseRepository recurringExpenseRepository;
  private final RecurringExpenseRecorder recorder;
  private final FamilyRepository familyRepository;
  private final Clock clock;

  /** 오늘 자동으로 기록할 설정이고 이번 달에 기록하지 않았으면 예정일로 지출을 만들고 true 를 돌려준다. */
  @Transactional
  public boolean generate(CustomUuid familyUuid, CustomUuid uuid) {
    Family family = familyRepository.lockActiveByUuid(familyUuid).orElse(null);
    if (family == null) {
      return false;
    }
    RecurringExpense setting =
        recurringExpenseRepository.findActiveByFamilyUuidAndUuid(familyUuid, uuid).orElse(null);
    if (setting == null) {
      return false;
    }

    // 잠금을 얻은 뒤 날짜를 구한다. 실행이 자정을 넘기면 이후 건은 새 날짜로 판단한다
    LocalDate today = LocalDate.now(clock.withZone(BusinessTime.ZONE));
    LocalDate dueDate = setting.autoRecordDate(today);
    if (dueDate == null) {
      return false;
    }
    YearMonth month = YearMonth.from(dueDate);
    if (recurringExpenseRepository.existsByRecurringExpenseUuidAndYearMonth(
        uuid.getValue(), month.toString())) {
      return false;
    }

    recorder.record(
        family,
        setting,
        month,
        CustomUuid.from(setting.getUserUuid()),
        setting.getAmount(),
        dueDate);
    log.info("Recurring expense recorded: recurringUuid={}, yearMonth={}", uuid.getValue(), month);
    return true;
  }
}
