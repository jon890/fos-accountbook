package com.bifos.accountbook.recurring.application.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 아직 지출로 기록하지 않은 반복 지출의 예정 건.
 *
 * @param awaitingConfirmation 자동으로 기록되지 않고 사용자의 확인을 기다린다
 */
public record UpcomingRecurringExpense(
    String name, LocalDate dueDate, BigDecimal amount, boolean awaitingConfirmation) {}
