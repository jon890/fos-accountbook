package com.bifos.accountbook.recurring.application.service;

import com.bifos.accountbook.expense.domain.entity.Expense;
import com.bifos.accountbook.expense.domain.repository.ExpenseRepository;
import com.bifos.accountbook.family.application.service.ExpenseHistoryClock;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.recurring.domain.entity.RecurringExpense;
import com.bifos.accountbook.recurring.domain.repository.RecurringExpenseRepository;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Component
@RequiredArgsConstructor
public class RecurringExpenseGenerator {

  private final RecurringExpenseRepository recurringExpenseRepository;
  private final ExpenseRepository expenseRepository;
  private final FamilyRepository familyRepository;
  private final ExpenseHistoryClock expenseHistoryClock;

  /**
   * 설정 하나로 이번 달 지출을 만든다. 넘겨받은 설정은 가족을 잠그기 전에 읽은 값이라 식별자만 쓰고, 첫 조회로 가족을 잠근 뒤 설정을 다시 읽는다. 그 사이 카테고리
   * 삭제가 설정을 기본 카테고리로 옮겼거나 설정이 끝났을 수 있다.
   */
  @Transactional
  public boolean generate(RecurringExpense listed, String yearMonth, LocalDate today) {
    String recurringUuid = listed.getUuid().getValue();
    Family family =
        familyRepository.lockActiveByUuid(CustomUuid.from(listed.getFamilyUuid())).orElse(null);
    if (family == null) {
      log.warn("Family not found for recurring expense: familyUuid={}", listed.getFamilyUuid());
      return false;
    }
    RecurringExpense template =
        recurringExpenseRepository.findActiveByUuid(listed.getUuid()).orElse(null);
    if (template == null) {
      log.info("Recurring expense ended before generation: recurringUuid={}", recurringUuid);
      return false;
    }

    if (recurringExpenseRepository.existsByRecurringExpenseUuidAndYearMonth(
        recurringUuid, yearMonth)) {
      log.warn(
          "Recurring expense already generated: recurringUuid={}, yearMonth={}",
          recurringUuid,
          yearMonth);
      return false;
    }

    // 만든 시각을 정한다 (ADR-B31)
    expenseHistoryClock.beginWrite(family.getUuid());

    LocalDateTime expenseDate = today.atTime(0, 0);

    Expense expense =
        Expense.builder()
            .family(family)
            .categoryUuid(CustomUuid.from(template.getCategoryUuid()))
            .userUuid(CustomUuid.from(template.getUserUuid()))
            .amount(template.getAmount())
            .description(template.getName())
            .date(expenseDate)
            .recurringExpenseUuid(recurringUuid)
            .yearMonth(yearMonth)
            .build();

    expenseRepository.save(expense);

    log.info(
        "Generated expense from recurring template: recurringUuid={}, familyUuid={}, amount={}",
        recurringUuid,
        template.getFamilyUuid(),
        template.getAmount());
    return true;
  }
}
