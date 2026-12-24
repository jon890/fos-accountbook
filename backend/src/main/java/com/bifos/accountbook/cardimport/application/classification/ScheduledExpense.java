package com.bifos.accountbook.cardimport.application.classification;

import java.math.BigDecimal;
import java.time.LocalDate;

/** 앞으로 기록될 정기 지출. */
public record ScheduledExpense(
    String name, LocalDate date, BigDecimal amount, boolean awaitingConfirmation) {}
