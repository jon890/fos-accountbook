package com.bifos.accountbook.cardimport.application.classification;

import com.bifos.accountbook.cardimport.application.classification.OriginalFinder.Originals;
import com.bifos.accountbook.cardimport.application.classification.Outcome.Cancelled;
import com.bifos.accountbook.cardimport.application.classification.Outcome.New;
import com.bifos.accountbook.cardimport.application.classification.Outcome.Registered;
import com.bifos.accountbook.cardimport.domain.value.CardFacts;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 취소를 끝낸 취소와 짝짓고, 원래 기록을 찾아 다음에 할 일을 정한다.
 *
 * <p>순서의 뜻과 이유는 {@code docs/features/card-transaction-import/design.md} 의 "취소" 가 소유한다.
 */
final class CancellationClassifier {

  private final Ledger ledger;
  private final Map<String, Resolution> resolutions;
  private final List<CardLine> cancellations;
  private final PurchaseClassifier purchases;
  private final Map<CardLine, Outcome> outcomes = new HashMap<>();
  private final Map<CardLine, ClosedCancellation> closedByLine = new HashMap<>();
  private final List<Closing> closings = new ArrayList<>();

  /**
   * @param cancellations 읽은 값이 온전한 취소 줄. rowIndex 순
   */
  CancellationClassifier(
      Ledger ledger,
      Map<String, Resolution> resolutions,
      List<CardLine> cancellations,
      PurchaseClassifier purchases) {
    this.ledger = ledger;
    this.resolutions = resolutions;
    this.cancellations = cancellations;
    this.purchases = purchases;
  }

  /** 구매를 8번까지 분류한 뒤 부른다. 구매의 9번과 10번도 여기서 끝낸다. */
  void classify() {
    pairWithClosed();
    outcomes.putAll(purchases.matchCancellations(cancellations, closedByLine::containsKey));
    purchases.finish();
    decide(newFinder());
  }

  Map<CardLine, Outcome> outcomes() {
    return outcomes;
  }

  List<Closing> closings() {
    return closings;
  }

  private OriginalFinder newFinder() {
    Map<CardLine, RecordKey> saved = new LinkedHashMap<>();
    purchases
        .outcomes()
        .forEach(
            (line, outcome) -> {
              if (outcome instanceof New) {
                saved.put(line, RecordKey.createdBy(line));
              } else if (outcome instanceof Registered registered && registered.addsCard()) {
                saved.put(line, registered.record());
              }
            });
    purchases.remaining().forEach(line -> saved.put(line, RecordKey.createdBy(line)));
    Map<CardLine, RecordKey> ordered = new LinkedHashMap<>();
    saved.keySet().stream()
        .sorted(Comparator.comparingInt(CardLine::rowIndex))
        .forEach(line -> ordered.put(line, saved.get(line)));
    return new OriginalFinder(ledger, ordered, purchases.pending());
  }

  private void pairWithClosed() {
    Map<String, ClosedCancellation> closedByNumber = new HashMap<>();
    ledger.closedCancellations().forEach(closed -> closedByNumber.put(closed.number(), closed));
    for (CardLine line : cancellations) {
      ClosedCancellation closed = closedByNumber.get(line.number());
      if (closed != null) {
        closedByLine.put(line, closed);
      }
    }
    OriginalFinder finder = newFinder();
    pair((line, closed) -> line.sameApproval(closed.facts()));
    pair((line, closed) -> line.sameTime(closed.facts()));
    pair((line, closed) -> hasNoOtherOriginal(line, closed, finder));
  }

  private void pair(PairCondition condition) {
    for (CardLine line : cancellations) {
      if (closedByLine.containsKey(line)) {
        continue;
      }
      ledger.closedCancellations().stream()
          .filter(closed -> !closedByLine.containsValue(closed))
          .filter(closed -> looksSame(line.facts(), closed.facts()))
          .filter(closed -> condition.test(line.facts(), closed))
          .findFirst()
          .ifPresent(closed -> closedByLine.put(line, closed));
    }
  }

  private static boolean looksSame(CardFacts line, CardFacts closed) {
    return line.sameCompany(closed)
        && line.date().equals(closed.date())
        && line.sameAmount(closed)
        && line.cardMatches(closed)
        && !line.differentApproval(closed)
        && !line.differentTime(closed)
        && (line.sameApproval(closed) || line.similarMerchant(closed));
  }

  /** 다른 구매의 취소로 볼 만한 기록이 없다. 끝낼 때 사용자가 모른다고 한 기록은 다시 묻지 않는다. */
  private static boolean hasNoOtherOriginal(
      CardFacts line, ClosedCancellation closed, OriginalFinder finder) {
    if (finder.isPending(line)) {
      return false;
    }
    List<RecordKey> found = finder.find(line).records();
    if (closed.record() != null) {
      return found.isEmpty() || found.equals(List.of(closed.record()));
    }
    return found.stream()
        .map(key -> finder.record(key).createdAt())
        .allMatch(createdAt -> createdAt != null && !createdAt.isAfter(closed.closedAt()));
  }

  private void decide(OriginalFinder finder) {
    Map<CardLine, Originals> originalsByLine = new LinkedHashMap<>();
    for (CardLine line : cancellations) {
      if (outcomes.containsKey(line)) {
        continue;
      }
      ClosedCancellation closed = closedByLine.get(line);
      CardFacts facts = line.facts();
      Set<RecordKey> reopening = Set.of();
      if (closed != null) {
        facts = facts.filledFrom(closed.facts());
        reopening = newOriginals(facts, closed, finder);
        if (reopening.isEmpty() && !finder.isPending(facts)) {
          outcomes.put(line, Cancelled.of(CancellationStatus.ALREADY_HANDLED));
          continue;
        }
      }
      if (finder.isPending(facts)) {
        outcomes.put(line, Cancelled.of(CancellationStatus.PURCHASE_PENDING));
        continue;
      }
      Originals originals = withReopened(finder.find(facts), reopening, closed, finder);
      if (!close(line, originals)) {
        originalsByLine.put(line, originals);
      }
    }
    decideStatus(originalsByLine, finder);
  }

  /** 취소를 끝낸 뒤에 나타난, 원래 구매로 보이는 카드 거래의 기록. */
  private Set<RecordKey> newOriginals(
      CardFacts facts, ClosedCancellation closed, OriginalFinder finder) {
    Set<RecordKey> fresh = freshRecords();
    Set<RecordKey> found = new LinkedHashSet<>();
    for (CardPurchase purchase : finder.purchases()) {
      RecordKey key = purchase.record();
      if (!key.equals(closed.record())
          && !purchase.facts().differentApproval(facts)
          && OriginalFinder.matchesAny(purchase, facts)
          && (purchase.savedAt() == null
              ? fresh.contains(key)
              : isLinkedAfter(key, closed.closedAt()))) {
        found.add(key);
      }
    }
    return found;
  }

  /** 이 요청에서 새로 저장하거나 처음 연결하는 구매의 기록. 저장된 거래를 다르게 읽은 줄은 뺀다. */
  private Set<RecordKey> freshRecords() {
    Set<RecordKey> fresh = new HashSet<>();
    purchases
        .outcomes()
        .forEach(
            (line, outcome) -> {
              if (outcome instanceof New) {
                fresh.add(RecordKey.createdBy(line));
              } else if (outcome instanceof Registered registered
                  && registered.addsCard()
                  && !registered.readsStoredCard()) {
                fresh.add(registered.record());
              }
            });
    return fresh;
  }

  private boolean isLinkedAfter(RecordKey key, LocalDateTime closedAt) {
    return ledger.cardsOf(key).stream().allMatch(card -> card.createdAt().isAfter(closedAt));
  }

  private static Originals withReopened(
      Originals originals,
      Set<RecordKey> reopening,
      ClosedCancellation closed,
      OriginalFinder finder) {
    if (closed == null) {
      return originals;
    }
    Set<RecordKey> records = new LinkedHashSet<>(originals.records());
    records.addAll(reopening);
    if (closed.record() != null) {
      records.add(closed.record());
    }
    records.removeIf(key -> finder.record(key) == null);
    return new Originals(List.copyOf(records), originals.uncertain());
  }

  /** 끝냈다는 답이 있으면 저장할 값을 정한다. 후보도 기록도 없으면 기억할 것이 없어 저장하지 않는다. */
  private boolean close(CardLine line, Originals originals) {
    Resolution resolution = resolutions.get(line.number());
    if (resolution == null || originals.records().isEmpty() && resolution.record() == null) {
      return false;
    }
    ClosedCancellation reopened = closedByLine.get(line);
    ClosedCancellation same = reopened != null ? null : findSameClosed(line, resolution.record());
    if (same != null) {
      closedByLine.put(line, same);
    }
    ClosedCancellation updated = reopened != null ? reopened : same;
    closings.add(
        new Closing(
            line, resolution.record(), updated == null ? null : updated.id(), same != null));
    outcomes.put(line, Cancelled.of(CancellationStatus.ALREADY_HANDLED));
    return true;
  }

  /** 짝이 없는 저장된 행 가운데 기록이 같은, 같은 취소로 보이는 행. 취소 하나를 두 행으로 저장하지 않는다. */
  private ClosedCancellation findSameClosed(CardLine line, RecordKey record) {
    return ledger.closedCancellations().stream()
        .filter(closed -> !closedByLine.containsValue(closed))
        .filter(closed -> Objects.equals(closed.record(), record))
        .filter(closed -> looksSame(line.facts(), closed.facts()))
        .findFirst()
        .orElse(null);
  }

  private void decideStatus(Map<CardLine, Originals> originalsByLine, OriginalFinder finder) {
    Map<RecordKey, BigDecimal> totals = new HashMap<>();
    originalsByLine.forEach(
        (line, originals) -> {
          if (isDecided(originals)) {
            totals.merge(originals.records().getFirst(), line.facts().amount(), BigDecimal::add);
          }
        });
    originalsByLine.forEach(
        (line, originals) -> outcomes.put(line, statusOf(originals, totals, finder)));
  }

  private static boolean isDecided(Originals originals) {
    return originals.records().size() == 1 && !originals.uncertain();
  }

  private static Outcome statusOf(
      Originals originals, Map<RecordKey, BigDecimal> totals, OriginalFinder finder) {
    if (originals.records().isEmpty()) {
      return Cancelled.of(CancellationStatus.NOT_RECORDED);
    }
    if (!isDecided(originals)) {
      return new Cancelled(
          CancellationStatus.CONFIRM_ORIGINAL, BigDecimal.ZERO, originals.records());
    }
    RecordKey key = originals.records().getFirst();
    LedgerRecord record = finder.record(key);
    BigDecimal total = totals.get(key);
    CancellationStatus status;
    if (record.isSettled()) {
      status = CancellationStatus.ALREADY_HANDLED;
    } else if (total.compareTo(record.amount()) >= 0) {
      status = CancellationStatus.CONFIRM_DELETE;
    } else {
      status = CancellationStatus.CONFIRM_REFUND;
    }
    return new Cancelled(status, total, originals.records());
  }

  private interface PairCondition {
    boolean test(CardFacts line, ClosedCancellation closed);
  }
}
