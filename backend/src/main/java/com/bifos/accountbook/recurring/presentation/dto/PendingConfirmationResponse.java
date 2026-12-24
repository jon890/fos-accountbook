package com.bifos.accountbook.recurring.presentation.dto;

import com.bifos.accountbook.category.application.dto.CategoryInfo;
import com.bifos.accountbook.recurring.application.dto.RecurringExpenseDto;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 확인을 기다리는 예정 건.
 *
 * @param amount 설정 금액
 * @param yearMonth 예정한 달(YYYY-MM). 확인 요청에 그대로 보낸다
 */
public record PendingConfirmationResponse(
    String recurringExpenseUuid,
    String name,
    BigDecimal amount,
    String categoryUuid,
    CategoryInfo category,
    String yearMonth,
    LocalDate dueDate) {

  public static PendingConfirmationResponse from(RecurringExpenseDto.PendingConfirmation pending) {
    return new PendingConfirmationResponse(
        pending.recurringExpenseUuid(),
        pending.name(),
        pending.amount(),
        pending.categoryUuid(),
        pending.category(),
        pending.month().toString(),
        pending.dueDate());
  }
}
