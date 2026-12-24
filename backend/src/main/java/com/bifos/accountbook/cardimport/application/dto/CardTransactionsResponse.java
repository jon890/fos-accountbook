package com.bifos.accountbook.cardimport.application.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** 미리보기와 등록이 함께 쓰는 결과. 모든 줄은 앞의 다섯 목록 가운데 한 곳에만 rowIndex 순으로 나온다. */
public record CardTransactionsResponse(
    String familyUuid,
    boolean applied,
    List<NewTransaction> newTransactions,
    List<AlreadyRegistered> alreadyRegistered,
    List<PossibleMatch> possibleMatches,
    List<Cancellation> cancellations,
    List<Skipped> skipped,
    List<String> newPaymentMethods) {

  /** 새 거래. 미리보기에서는 uuid 가 null 이다. */
  public record NewTransaction(
      int rowIndex,
      String transactionNumber,
      LocalDate date,
      BigDecimal amount,
      String merchant,
      String recordType,
      String uuid,
      String categoryName,
      boolean categoryDefaulted,
      String paymentMethodName,
      String firstPaymentMonth) {}

  public record AlreadyRegistered(
      int rowIndex,
      String transactionNumber,
      LocalDate date,
      BigDecimal amount,
      String merchant,
      String matchedBy,
      LedgerItem record) {}

  public record PossibleMatch(
      int rowIndex,
      String transactionNumber,
      LocalDate date,
      BigDecimal amount,
      String merchant,
      String reason,
      List<LedgerItem> candidates,
      Scheduled scheduled) {}

  public record Cancellation(
      int rowIndex,
      String transactionNumber,
      LocalDate date,
      BigDecimal amount,
      String merchant,
      String status,
      BigDecimal cancelTotal,
      List<LedgerItem> candidates) {}

  public record Skipped(
      int rowIndex, LocalDate date, BigDecimal amount, String merchant, String reason) {}

  /** 대조한 지출이나 할부. 할부는 date 가 null 이고 amount 는 총액이다. */
  public record LedgerItem(
      String recordType,
      String uuid,
      LocalDate date,
      BigDecimal amount,
      String startMonth,
      String description,
      BigDecimal refundAmount,
      BigDecimal netAmount,
      boolean createdByImport,
      boolean deleted) {}

  public record Scheduled(
      String name, LocalDate date, BigDecimal amount, boolean awaitingConfirmation) {}
}
