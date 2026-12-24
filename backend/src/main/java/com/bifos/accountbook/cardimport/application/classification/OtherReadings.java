package com.bifos.accountbook.cardimport.application.classification;

import com.bifos.accountbook.cardimport.application.classification.Outcome.Asked;
import com.bifos.accountbook.cardimport.application.classification.Outcome.Registered;
import com.bifos.accountbook.cardimport.domain.value.CardFacts;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** 저장된 카드 거래를 다른 화면에서 다르게 읽은 줄을 찾는다(분류 4번). */
final class OtherReadings {

  private final Ledger ledger;
  private final List<StoredCard> comparable;

  /**
   * @param sameNumberCards 이 요청의 줄과 거래 번호가 같은 저장된 카드 거래. 이 행과, 같은 결제를 다르게 읽은 행은 이미 짝이 있으므로 비교하지 않는다
   */
  OtherReadings(Ledger ledger, List<StoredCard> sameNumberCards) {
    this.ledger = ledger;
    this.comparable =
        ledger.cards().stream()
            .filter(card -> sameNumberCards.stream().noneMatch(paired -> samePayment(paired, card)))
            .toList();
  }

  private static boolean samePayment(StoredCard paired, StoredCard card) {
    return paired.record().equals(card.record())
        && paired.facts().sameCompany(card.facts())
        && paired.facts().date().equals(card.facts().date())
        && paired.facts().sameAmount(card.facts());
  }

  /**
   * 다르게 읽은 줄의 결과만 돌려준다.
   *
   * @param answeredRecords 사용자의 답으로 이 요청에서 연결한 기록
   */
  Map<CardLine, Outcome> classify(List<CardLine> lines, Set<RecordKey> answeredRecords) {
    Map<CardLine, Reading> readings = new LinkedHashMap<>();
    Map<RecordKey, Integer> claims = new HashMap<>();
    answeredRecords.forEach(record -> claims.merge(record, 1, Integer::sum));
    for (CardLine line : lines) {
      Reading reading = read(line);
      if (reading != null) {
        readings.put(line, reading);
        reading.claimed().forEach(record -> claims.merge(record, 1, Integer::sum));
      }
    }
    Map<CardLine, Outcome> outcomes = new HashMap<>();
    readings.forEach((line, reading) -> outcomes.put(line, outcomeOf(reading, claims)));
    return outcomes;
  }

  private static Outcome outcomeOf(Reading reading, Map<RecordKey, Integer> claims) {
    if (reading.reason() != null) {
      return Asked.of(reading.reason(), reading.records());
    }
    RecordKey record = reading.records().getFirst();
    if (!reading.certain() && claims.get(record) > 1) {
      return Asked.of(AskReason.SEVERAL_RECORDS, reading.records());
    }
    return new Registered(MatchedBy.OTHER_READING, record, true);
  }

  /** 다르게 읽은 줄이 아니면 null. */
  private Reading read(CardLine line) {
    Reading byApproval = readByApproval(line.facts());
    return byApproval != null ? byApproval : readWithoutApproval(line.facts());
  }

  private Reading readByApproval(CardFacts facts) {
    List<StoredCard> sameApproval =
        comparable.stream().filter(card -> isSameApprovalOnDate(facts, card.facts())).toList();
    if (sameApproval.isEmpty()) {
      return null;
    }
    List<RecordKey> matched = recordsOf(sameApproval, card -> card.facts().cardMatches(facts));
    if (matched.isEmpty()) {
      return Reading.asked(AskReason.CARD_DIFFERS, recordsOf(sameApproval, card -> true));
    }
    return matched.size() == 1
        ? new Reading(null, matched, matched, true)
        : new Reading(AskReason.SEVERAL_RECORDS, matched, matched, false);
  }

  private Reading readWithoutApproval(CardFacts facts) {
    List<StoredCard> sameDay =
        comparable.stream().filter(card -> mayBeSameWithoutApproval(facts, card.facts())).toList();
    List<StoredCard> sameAmount =
        sameDay.stream()
            .filter(card -> card.facts().sameAmount(facts))
            .filter(card -> !hasOtherApproval(facts, card.record()))
            .toList();
    List<RecordKey> similar = recordsOf(sameAmount, card -> card.facts().similarMerchant(facts));
    if (similar.size() == 1 && !hasOtherTime(facts, similar.getFirst())) {
      return new Reading(null, similar, similar, false);
    }
    if (!similar.isEmpty()) {
      return new Reading(AskReason.SEVERAL_RECORDS, similar, similar, false);
    }
    List<RecordKey> exchanged =
        recordsOf(
            sameDay,
            card ->
                card.facts().onlyOneIsForeign(facts)
                    && !card.facts().sameAmount(facts)
                    && card.facts().similarMerchant(facts));
    if (!exchanged.isEmpty()) {
      return Reading.asked(AskReason.AMOUNT_DIFFERS, exchanged);
    }
    return sameAmount.isEmpty()
        ? null
        : Reading.asked(AskReason.MERCHANT_DIFFERS, recordsOf(sameAmount, card -> true));
  }

  private static boolean isSameApprovalOnDate(CardFacts facts, CardFacts other) {
    return facts.sameApproval(other) && facts.date().equals(other.date());
  }

  /** 금액과 이름을 빼고, 승인번호 없이 같은 결제일 수 있다. */
  private static boolean mayBeSameWithoutApproval(CardFacts facts, CardFacts other) {
    return !facts.bothApproved(other)
        && facts.sameCompany(other)
        && facts.date().equals(other.date())
        && facts.cardMatches(other)
        && !facts.differentTime(other);
  }

  /** 승인번호가 한쪽에만 있는 두 줄이 이름까지 같은 결제로 보인다. */
  static boolean isSamePurchase(CardFacts facts, CardFacts other) {
    return (facts.approvalNumber() == null) != (other.approvalNumber() == null)
        && mayBeSameWithoutApproval(facts, other)
        && facts.sameAmount(other)
        && facts.similarMerchant(other);
  }

  /** 사용자가 연결한 줄이 그 기록의 저장된 카드 거래를 다시 읽은 것이다. 이름은 사용자가 이미 확인했으므로 보지 않는다. */
  static boolean readsCardOf(CardFacts facts, List<StoredCard> cards) {
    return cards.stream()
        .map(StoredCard::facts)
        .anyMatch(
            card ->
                isSameApprovalOnDate(facts, card)
                    || mayBeSameWithoutApproval(facts, card)
                        && (facts.sameAmount(card) || facts.onlyOneIsForeign(card)));
  }

  /** 같은 날 같은 금액의 다른 승인이 그 기록에 이미 연결돼 있다. 같은 가게에서 두 번 샀다. */
  private boolean hasOtherApproval(CardFacts facts, RecordKey record) {
    return sameDayAndAmount(facts, record).stream().anyMatch(facts::differentApproval);
  }

  private boolean hasOtherTime(CardFacts facts, RecordKey record) {
    return sameDayAndAmount(facts, record).stream().anyMatch(facts::differentTime);
  }

  private List<CardFacts> sameDayAndAmount(CardFacts facts, RecordKey record) {
    return ledger.cardsOf(record).stream()
        .map(StoredCard::facts)
        .filter(
            card ->
                facts.sameCompany(card)
                    && facts.date().equals(card.date())
                    && facts.sameAmount(card))
        .toList();
  }

  private static List<RecordKey> recordsOf(
      List<StoredCard> cards, Predicate<StoredCard> condition) {
    return cards.stream().filter(condition).map(StoredCard::record).distinct().toList();
  }

  /**
   * @param reason 물을 이유. 한 기록으로 정해졌으면 null
   * @param claimed 이름까지 비슷해 이 줄이 가리키는 것으로 세는 기록
   * @param certain 승인번호로 확인돼 다른 줄과 겹쳐도 묻지 않는다
   */
  private record Reading(
      AskReason reason, List<RecordKey> records, List<RecordKey> claimed, boolean certain) {

    static Reading asked(AskReason reason, List<RecordKey> records) {
      return new Reading(reason, records, List.of(), false);
    }
  }
}
