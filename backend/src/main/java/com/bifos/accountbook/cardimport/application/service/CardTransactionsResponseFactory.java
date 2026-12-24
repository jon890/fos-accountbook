package com.bifos.accountbook.cardimport.application.service;

import com.bifos.accountbook.cardimport.application.classification.CardLine;
import com.bifos.accountbook.cardimport.application.classification.Classification;
import com.bifos.accountbook.cardimport.application.classification.Classification.ClassifiedLine;
import com.bifos.accountbook.cardimport.application.classification.Ledger;
import com.bifos.accountbook.cardimport.application.classification.LedgerRecord;
import com.bifos.accountbook.cardimport.application.classification.Outcome;
import com.bifos.accountbook.cardimport.application.classification.RecordKey;
import com.bifos.accountbook.cardimport.application.classification.ScheduledExpense;
import com.bifos.accountbook.cardimport.application.dto.CardTransactionsResponse;
import com.bifos.accountbook.cardimport.application.dto.CardTransactionsResponse.AlreadyRegistered;
import com.bifos.accountbook.cardimport.application.dto.CardTransactionsResponse.Cancellation;
import com.bifos.accountbook.cardimport.application.dto.CardTransactionsResponse.LedgerItem;
import com.bifos.accountbook.cardimport.application.dto.CardTransactionsResponse.NewTransaction;
import com.bifos.accountbook.cardimport.application.dto.CardTransactionsResponse.PossibleMatch;
import com.bifos.accountbook.cardimport.application.dto.CardTransactionsResponse.Scheduled;
import com.bifos.accountbook.cardimport.application.dto.CardTransactionsResponse.Skipped;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 분류 결과를 응답의 목록으로 나눈다. */
final class CardTransactionsResponseFactory {

  private final Ledger ledger;
  private final Map<Integer, CardLine> linesByRow;
  private final Map<Integer, RecordedTransaction> recorded;

  private CardTransactionsResponseFactory(
      Ledger ledger,
      Map<Integer, CardLine> linesByRow,
      Map<Integer, RecordedTransaction> recorded) {
    this.ledger = ledger;
    this.linesByRow = linesByRow;
    this.recorded = recorded;
  }

  /**
   * @param recorded 줄 번호별 새 거래의 기록
   */
  static CardTransactionsResponse create(
      String familyUuid,
      boolean applied,
      Classification classification,
      Ledger ledger,
      Map<Integer, RecordedTransaction> recorded,
      List<String> newPaymentMethods) {
    Map<Integer, CardLine> linesByRow =
        classification.lines().stream()
            .map(ClassifiedLine::line)
            .collect(Collectors.toMap(CardLine::rowIndex, Function.identity()));
    CardTransactionsResponse response =
        new CardTransactionsResponse(
            familyUuid,
            applied,
            new ArrayList<>(),
            new ArrayList<>(),
            new ArrayList<>(),
            new ArrayList<>(),
            new ArrayList<>(),
            newPaymentMethods);
    CardTransactionsResponseFactory factory =
        new CardTransactionsResponseFactory(ledger, linesByRow, recorded);
    classification.lines().forEach(line -> factory.add(response, line.line(), line.outcome()));
    return response;
  }

  private void add(CardTransactionsResponse response, CardLine line, Outcome outcome) {
    switch (outcome) {
      case Outcome.New ignored -> response.newTransactions().add(newTransaction(line));
      case Outcome.Registered registered ->
          response
              .alreadyRegistered()
              .add(
                  new AlreadyRegistered(
                      line.rowIndex(),
                      line.number(),
                      line.facts().date(),
                      line.facts().amount(),
                      line.facts().merchant(),
                      registered.matchedBy().apiValue(),
                      item(registered.record())));
      case Outcome.Asked asked ->
          response
              .possibleMatches()
              .add(
                  new PossibleMatch(
                      line.rowIndex(),
                      line.number(),
                      line.facts().date(),
                      line.facts().amount(),
                      line.facts().merchant(),
                      asked.reason().apiValue(),
                      items(asked.candidates()),
                      scheduled(asked.scheduled())));
      case Outcome.Cancelled cancelled ->
          response
              .cancellations()
              .add(
                  new Cancellation(
                      line.rowIndex(),
                      line.number(),
                      line.facts().date(),
                      line.facts().amount(),
                      line.facts().merchant(),
                      cancelled.status().apiValue(),
                      won(cancelled.cancelTotal()),
                      items(cancelled.candidates())));
      case Outcome.Skipped skipped ->
          response
              .skipped()
              .add(
                  new Skipped(
                      line.rowIndex(),
                      line.facts().date(),
                      line.facts().amount(),
                      line.facts().merchant(),
                      skipped.reason().apiValue()));
    }
  }

  private NewTransaction newTransaction(CardLine line) {
    RecordedTransaction saved = recorded.get(line.rowIndex());
    return new NewTransaction(
        line.rowIndex(),
        line.number(),
        line.facts().date(),
        line.facts().amount(),
        line.facts().merchant(),
        RecordKey.createdBy(line).type().apiValue(),
        saved.uuid(),
        saved.categoryName(),
        saved.categoryDefaulted(),
        saved.paymentMethodName(),
        line.isInstallment() ? line.startMonth().toString() : null);
  }

  private List<LedgerItem> items(List<RecordKey> keys) {
    return keys.stream().map(this::item).toList();
  }

  private LedgerItem item(RecordKey key) {
    boolean isNew = key.newRowIndex() != null;
    LedgerRecord record =
        isNew ? LedgerRecord.createdBy(linesByRow.get(key.newRowIndex())) : ledger.find(key);
    return new LedgerItem(
        key.type().apiValue(),
        isNew ? recorded.get(key.newRowIndex()).uuid() : key.uuid(),
        record.date(),
        won(record.amount()),
        record.startMonth() == null ? null : record.startMonth().toString(),
        record.description(),
        won(record.refundAmount()),
        won(record.amount().subtract(record.refundAmount())),
        isNew || ledger.isCreatedByImport(key),
        record.deleted());
  }

  private static Scheduled scheduled(ScheduledExpense scheduled) {
    return scheduled == null
        ? null
        : new Scheduled(
            scheduled.name(),
            scheduled.date(),
            won(scheduled.amount()),
            scheduled.awaitingConfirmation());
  }

  /** DB 의 소수 자리(4500.00)를 뺀다. */
  private static BigDecimal won(BigDecimal amount) {
    BigDecimal stripped = amount.stripTrailingZeros();
    return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
  }
}
