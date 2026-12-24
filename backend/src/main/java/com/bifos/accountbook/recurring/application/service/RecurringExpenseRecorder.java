package com.bifos.accountbook.recurring.application.service;

import com.bifos.accountbook.expense.domain.entity.Expense;
import com.bifos.accountbook.expense.domain.repository.ExpenseRepository;
import com.bifos.accountbook.family.application.service.ExpenseHistoryClock;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.recurring.domain.entity.RecurringExpense;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 반복 지출 설정으로 지출을 만든다. 자동 기록과 확인해서 기록이 함께 쓴다. 두 경우 모두 설정과 납부 달을 지출에 남겨, 월 예산에서 빠지고 한 달에 한 번만 기록되게
 * 한다.
 */
@Component
@RequiredArgsConstructor
public class RecurringExpenseRecorder {

  private static final String MONTHLY_UNIQUE_KEY = "uq_recurring_month";

  private final ExpenseRepository expenseRepository;
  private final ExpenseHistoryClock expenseHistoryClock;

  /**
   * 가족을 잠그고 설정을 다시 읽은 트랜잭션에서 부른다.
   *
   * @throws BusinessException 그 달의 지출이 이미 있으면 RECURRING_EXPENSE_ALREADY_RECORDED
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public Expense record(
      Family family,
      RecurringExpense setting,
      YearMonth month,
      CustomUuid userUuid,
      BigDecimal amount,
      LocalDate date) {
    // 만든 시각을 정한다 (ADR-B31)
    expenseHistoryClock.beginWrite(family.getUuid());
    try {
      return expenseRepository.save(
          Expense.builder()
              .family(family)
              .categoryUuid(CustomUuid.from(setting.getCategoryUuid()))
              .userUuid(userUuid)
              .amount(amount)
              .description(setting.getName())
              .date(date.atStartOfDay())
              .recurringExpenseUuid(setting.getUuid().getValue())
              .yearMonth(month.toString())
              .build());
    } catch (DataIntegrityViolationException e) {
      // 가족 잠금을 거치지 않은 쓰기가 같은 달을 먼저 넣은 경우만 바꾼다. 다른 제약 위반은 그대로 알린다
      String cause = e.getMostSpecificCause().getMessage();
      if (cause == null || !cause.contains(MONTHLY_UNIQUE_KEY)) {
        throw e;
      }
      throw new BusinessException(ErrorCode.RECURRING_EXPENSE_ALREADY_RECORDED);
    }
  }
}
