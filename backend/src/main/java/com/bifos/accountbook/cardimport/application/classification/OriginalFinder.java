package com.bifos.accountbook.cardimport.application.classification;

import com.bifos.accountbook.cardimport.domain.value.CardFacts;
import com.bifos.accountbook.cardimport.domain.value.MerchantName;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 취소의 원래 구매 기록을 찾는다. 저장된 카드 거래와 이 요청의 구매를 함께 본다. */
final class OriginalFinder {

  private static final int MAX_PURCHASE_AGE_DAYS = 90;
  private static final int MAX_START_MONTHS_BEFORE = 3;
  private static final int MAX_START_MONTHS_AFTER = 2;

  private final List<CardPurchase> purchases;
  private final Map<RecordKey, LedgerRecord> records = new LinkedHashMap<>();
  private final List<CardLine> pending;

  /**
   * @param savedNow 이 요청에서 저장하거나 연결하는 구매. 새로 만들 기록은 이 줄로 만든다
   * @param pending 사용자의 답을 기다리는 구매
   */
  OriginalFinder(Ledger ledger, Map<CardLine, RecordKey> savedNow, List<CardLine> pending) {
    ledger.records().forEach(record -> records.put(record.key(), record));
    this.purchases = new ArrayList<>();
    for (StoredCard card : ledger.cards()) {
      LedgerRecord record = records.get(card.record());
      purchases.add(
          new CardPurchase(
              card.facts(),
              card.record(),
              record == null ? null : record.startMonth(),
              card.createdAt()));
    }
    savedNow.forEach(
        (line, key) -> {
          LedgerRecord record =
              records.computeIfAbsent(key, created -> LedgerRecord.createdBy(line));
          purchases.add(new CardPurchase(line.facts(), key, record.startMonth(), null));
        });
    this.pending = pending;
  }

  List<CardPurchase> purchases() {
    return purchases;
  }

  LedgerRecord record(RecordKey key) {
    return records.get(key);
  }

  Originals find(CardFacts cancellation) {
    List<RecordKey> byApproval = findByApproval(cancellation);
    if (!byApproval.isEmpty()) {
      return new Originals(byApproval, false);
    }
    List<RecordKey> byAmount =
        purchases.stream()
            .filter(purchase -> matchesByAmount(purchase.facts(), cancellation))
            .map(CardPurchase::record)
            .filter(records::containsKey)
            .distinct()
            .toList();
    if (byAmount.stream().anyMatch(key -> !records.get(key).isSettled())) {
      return new Originals(byAmount, false);
    }
    // 이미 처리한 구매와 금액이 우연히 같은, 다른 지출의 부분 취소일 수 있다
    Set<RecordKey> found = new LinkedHashSet<>(byAmount);
    records.values().stream()
        .filter(record -> matchesByName(record, cancellation))
        .map(LedgerRecord::key)
        .forEach(found::add);
    List<RecordKey> candidates = List.copyOf(found);
    boolean uncertain =
        byAmount.isEmpty() && candidates.stream().anyMatch(key -> isUncertain(key, cancellation));
    return new Originals(candidates, uncertain);
  }

  /** 답을 기다리는 구매가 이 취소의 원래 구매일 수 있다. */
  boolean isPending(CardFacts cancellation) {
    boolean recorded = !findByApproval(cancellation).isEmpty();
    return pending.stream()
        .anyMatch(
            line ->
                matchesByApproval(line.facts(), cancellation)
                    || matchesByAmount(line.facts(), cancellation)
                    || !recorded
                        && matchesByName(
                            line.facts(),
                            line.isInstallment() ? line.startMonth() : null,
                            cancellation));
  }

  /** 원래 기록 찾기의 세 조건 가운데 하나에 맞는다. */
  static boolean matchesAny(CardPurchase purchase, CardFacts cancellation) {
    return matchesByApproval(purchase.facts(), cancellation)
        || matchesByAmount(purchase.facts(), cancellation)
        || matchesByName(purchase.facts(), purchase.installmentStartMonth(), cancellation);
  }

  /** 승인번호가 같은 구매 가운데 가장 최근 것의 기록. */
  private List<RecordKey> findByApproval(CardFacts cancellation) {
    List<CardPurchase> matched =
        purchases.stream()
            .filter(purchase -> records.containsKey(purchase.record()))
            .filter(purchase -> matchesByApproval(purchase.facts(), cancellation))
            .toList();
    LocalDate latest =
        matched.stream()
            .map(purchase -> purchase.facts().date())
            .max(LocalDate::compareTo)
            .orElse(null);
    return matched.stream()
        .filter(purchase -> purchase.facts().date().equals(latest))
        .map(CardPurchase::record)
        .distinct()
        .toList();
  }

  // 1번
  private static boolean matchesByApproval(CardFacts purchase, CardFacts cancellation) {
    return purchase.sameApproval(cancellation)
        && purchase.cardMatches(cancellation)
        && !purchase.date().isAfter(cancellation.date());
  }

  // 2번
  private static boolean matchesByAmount(CardFacts purchase, CardFacts cancellation) {
    return !purchase.bothApproved(cancellation)
        && purchase.sameCompany(cancellation)
        && purchase.sameAmount(cancellation)
        && purchase.cardMatches(cancellation)
        && purchase.similarMerchant(cancellation)
        && isWithinPeriod(purchase.date(), cancellation.date());
  }

  // 3번
  private static boolean matchesByName(LedgerRecord record, CardFacts cancellation) {
    int compared = record.amount().compareTo(cancellation.amount());
    return (record.deleted() ? compared == 0 : compared >= 0)
        && MerchantName.isSimilar(record.description(), cancellation.merchant())
        && (record.isExpense()
            ? isWithinPeriod(record.date(), cancellation.date())
            : startsNear(record.startMonth(), cancellation.date()));
  }

  /** 기록 대신 카드 거래의 값을 3번의 조건으로 비교한다. */
  private static boolean matchesByName(
      CardFacts purchase, YearMonth installmentStartMonth, CardFacts cancellation) {
    BigDecimal amount = purchase.amount();
    return !purchase.differentApproval(cancellation)
        && purchase.similarMerchant(cancellation)
        && amount.compareTo(cancellation.amount()) >= 0
        && (installmentStartMonth == null
            ? isWithinPeriod(purchase.date(), cancellation.date())
            : startsNear(installmentStartMonth, cancellation.date()));
  }

  private static boolean isWithinPeriod(LocalDate purchased, LocalDate cancelled) {
    return !purchased.isAfter(cancelled)
        && !purchased.isBefore(cancelled.minusDays(MAX_PURCHASE_AGE_DAYS));
  }

  private static boolean startsNear(YearMonth startMonth, LocalDate cancelled) {
    YearMonth month = YearMonth.from(cancelled);
    return !startMonth.isBefore(month.minusMonths(MAX_START_MONTHS_BEFORE))
        && !startMonth.isAfter(month.plusMonths(MAX_START_MONTHS_AFTER));
  }

  /** 3번에서만 찾은 기록이 지운 것이거나 다른 승인의 구매다. 다른 지출의 취소일 수 있다. */
  private boolean isUncertain(RecordKey key, CardFacts cancellation) {
    return records.get(key).deleted()
        || purchases.stream()
            .filter(purchase -> purchase.record().equals(key))
            .anyMatch(purchase -> purchase.facts().differentApproval(cancellation));
  }

  /**
   * @param uncertain 후보가 하나뿐이어도 어느 기록의 취소인지 확인해야 한다
   */
  record Originals(List<RecordKey> records, boolean uncertain) {}
}
