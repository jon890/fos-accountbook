package com.bifos.accountbook.cardimport.application.classification;

import com.bifos.accountbook.cardimport.domain.value.CardRecordType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 분류할 때 대조하는, 가족의 저장된 카드 거래와 기록. */
public final class Ledger {

  private final List<StoredCard> cards;
  private final List<ClosedCancellation> closedCancellations;
  private final List<LedgerRecord> records;
  private final List<ScheduledExpense> scheduledExpenses;
  private final Map<RecordKey, LedgerRecord> recordsByKey;
  private final Map<RecordKey, List<StoredCard>> cardsByRecord;

  /** 처리를 마친 취소는 저장한 순서로 준다. */
  public Ledger(
      List<StoredCard> cards,
      List<ClosedCancellation> closedCancellations,
      List<LedgerRecord> records,
      List<ScheduledExpense> scheduledExpenses) {
    this.cards = List.copyOf(cards);
    this.closedCancellations = List.copyOf(closedCancellations);
    this.records = List.copyOf(records);
    this.scheduledExpenses = List.copyOf(scheduledExpenses);
    this.recordsByKey =
        records.stream().collect(Collectors.toMap(LedgerRecord::key, Function.identity()));
    this.cardsByRecord = cards.stream().collect(Collectors.groupingBy(StoredCard::record));
  }

  List<StoredCard> cards() {
    return cards;
  }

  List<ClosedCancellation> closedCancellations() {
    return closedCancellations;
  }

  List<LedgerRecord> records() {
    return records;
  }

  List<ScheduledExpense> scheduledExpenses() {
    return scheduledExpenses;
  }

  /** 없으면 null. */
  public LedgerRecord find(RecordKey key) {
    return recordsByKey.get(key);
  }

  List<StoredCard> cardsOf(RecordKey key) {
    return cardsByRecord.getOrDefault(key, List.of());
  }

  boolean isLinked(RecordKey key) {
    return cardsByRecord.containsKey(key);
  }

  public boolean isCreatedByImport(RecordKey key) {
    return cardsOf(key).stream().anyMatch(StoredCard::createdRecord);
  }

  BigDecimal linkedAmount(RecordKey key) {
    return cardsOf(key).stream()
        .filter(card -> !card.otherReading())
        .map(card -> card.facts().amount())
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  List<LedgerRecord> activeRecords(CardRecordType type) {
    return records.stream()
        .filter(record -> record.key().type() == type && !record.deleted())
        .toList();
  }
}
