package com.bifos.accountbook.expense.application.dto;

import com.bifos.accountbook.expense.domain.entity.Expense;
import com.bifos.accountbook.expense.domain.value.ExpenseStatus;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/** 다른 모듈이 거래와 대조할 지출. 지운 지출도 담는다. */
public record ExpenseRecord(
    CustomUuid uuid,
    LocalDate date,
    BigDecimal amount,
    BigDecimal refundAmount,
    String description,
    boolean deleted,
    LocalDateTime createdAt) {

  public static ExpenseRecord from(Expense expense) {
    return new ExpenseRecord(
        expense.getUuid(),
        expense.getDate().toLocalDate(),
        expense.getAmount(),
        expense.getRefundAmount(),
        expense.getDescription(),
        expense.getStatus() == ExpenseStatus.DELETED,
        expense.getCreatedAt());
  }
}
