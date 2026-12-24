package com.bifos.accountbook.cardimport.application.classification;

import com.bifos.accountbook.cardimport.application.classification.Outcome.Asked;
import com.bifos.accountbook.cardimport.application.classification.Outcome.Cancelled;
import com.bifos.accountbook.cardimport.application.classification.Outcome.New;
import com.bifos.accountbook.cardimport.application.classification.Outcome.Registered;
import com.bifos.accountbook.cardimport.application.classification.Outcome.Skipped;
import com.bifos.accountbook.cardimport.domain.value.CardFacts;
import com.bifos.accountbook.cardimport.domain.value.CardRecordType;
import com.bifos.accountbook.cardimport.domain.value.MerchantName;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 구매를 정해진 순서로 분류한다. 순서마다 남은 줄을 모두 본 뒤 결과를 정하므로 줄의 순서가 결과를 바꾸지 않는다.
 *
 * <p>순서의 뜻과 이유는 {@code docs/features/card-transaction-import/design.md} 의 "분류" 가 소유한다.
 */
final class PurchaseClassifier {

  private static final int MAX_DAY_DIFFERENCE = 1;
  private static final int MAX_INSTALLMENT_START_DELAY_MONTHS = 2;

  private final Ledger ledger;
  private final Map<String, Resolution> resolutions;
  private final List<CardLine> purchases;
  private final Map<CardLine, Outcome> outcomes = new HashMap<>();

  /** 5번에서 물을 줄과, 그 줄이 다르게 읽은 것으로 보이는 같은 요청의 구매. */
  private final Map<CardLine, List<CardLine>> repeated = new HashMap<>();

  /**
   * @param purchases 읽은 값이 온전한 구매 줄. rowIndex 순
   */
  PurchaseClassifier(Ledger ledger, Map<String, Resolution> resolutions, List<CardLine> purchases) {
    this.ledger = ledger;
    this.resolutions = resolutions;
    this.purchases = purchases;
  }

  /** 1번부터 8번까지 분류한다. */
  void classifyUntilScheduled() {
    skipDuplicates();
    List<StoredCard> sameNumberCards = matchNumbers();
    matchClosedCancellations();
    applyResolutions();
    outcomes.putAll(
        new OtherReadings(ledger, sameNumberCards).classify(remaining(), answeredRecords()));
    findRepeated();
    matchUnlinkedRecords();
    matchByName();
    matchScheduled();
    settleRepeated(false);
  }

  /** 9번: 같은 요청의 전액 취소와 짝이 된 구매를 뺀다. 짝이 된 취소와 그 결과를 돌려준다. */
  Map<CardLine, Outcome> matchCancellations(
      List<CardLine> cancellations, Predicate<CardLine> isClosed) {
    Map<CardLine, Outcome> matched = new HashMap<>();
    List<CardLine> ordered =
        cancellations.stream()
            .sorted(
                Comparator.comparing((CardLine line) -> line.facts().date())
                    .thenComparing(CardLine::rowIndex))
            .toList();
    for (CardLine cancellation : ordered) {
      remaining().stream()
          .filter(purchase -> FullCancellation.matches(purchase.facts(), cancellation.facts()))
          .max(
              Comparator.comparing((CardLine line) -> line.facts().date())
                  .thenComparing(CardLine::rowIndex, Comparator.reverseOrder()))
          .ifPresent(
              purchase -> {
                Outcome outcome =
                    Cancelled.of(
                        isClosed.test(cancellation)
                            ? CancellationStatus.ALREADY_HANDLED
                            : CancellationStatus.NOT_RECORDED);
                outcomes.put(purchase, outcome);
                matched.put(cancellation, outcome);
              });
    }
    return matched;
  }

  /** 10번: 남은 구매는 새 거래다. 9번까지 기다린 줄의 결과도 정한다. */
  void finish() {
    remaining().forEach(line -> outcomes.put(line, new New()));
    settleRepeated(true);
  }

  Map<CardLine, Outcome> outcomes() {
    return outcomes;
  }

  /** 아직 결과가 없는 구매. 9번을 기다리는 되풀이된 줄은 뺀다. */
  List<CardLine> remaining() {
    return purchases.stream()
        .filter(line -> !outcomes.containsKey(line) && !repeated.containsKey(line))
        .toList();
  }

  /** 사용자의 답을 기다리는 구매. 9번을 기다리는 되풀이된 줄을 넣는다. */
  List<CardLine> pending() {
    return purchases.stream()
        .filter(line -> outcomes.get(line) instanceof Asked || repeated.containsKey(line))
        .toList();
  }

  // 1번
  private void skipDuplicates() {
    List<CardLine> kept = new ArrayList<>();
    purchases.stream()
        .filter(line -> line.facts().approvalNumber() != null)
        .sorted(
            Comparator.comparing((CardLine line) -> line.facts().visibleCardDigits())
                .reversed()
                .thenComparing(CardLine::rowIndex))
        .forEach(
            line -> {
              if (kept.stream().anyMatch(other -> isDuplicate(line.facts(), other.facts()))) {
                outcomes.put(line, new Skipped(SkipReason.DUPLICATE_ROW));
              } else {
                kept.add(line);
              }
            });
  }

  private static boolean isDuplicate(CardFacts facts, CardFacts other) {
    return facts.sameApproval(other)
        && facts.date().equals(other.date())
        && facts.cardMatches(other);
  }

  // 2번
  private List<StoredCard> matchNumbers() {
    Map<String, StoredCard> cardsByNumber = new HashMap<>();
    ledger.cards().forEach(card -> cardsByNumber.put(card.number(), card));
    List<StoredCard> matched = new ArrayList<>();
    for (CardLine line : remaining()) {
      StoredCard card = cardsByNumber.get(line.number());
      if (card != null) {
        outcomes.put(line, new Registered(MatchedBy.TRANSACTION_NUMBER, card.record(), false));
        matched.add(card);
      }
    }
    return matched;
  }

  // 2-1번
  private void matchClosedCancellations() {
    for (CardLine line : remaining()) {
      if (ledger.closedCancellations().stream()
          .anyMatch(closed -> FullCancellation.matches(line.facts(), closed.facts()))) {
        outcomes.put(line, Cancelled.of(CancellationStatus.ALREADY_HANDLED));
      }
    }
  }

  // 3번
  private void applyResolutions() {
    for (CardLine line : remaining()) {
      Resolution resolution = resolutions.get(line.number());
      if (resolution != null) {
        outcomes.put(line, resolved(line, resolution));
      }
    }
  }

  private Outcome resolved(CardLine line, Resolution resolution) {
    if (resolution.action() == Resolution.Action.CREATE) {
      return new New();
    }
    RecordKey key = resolution.record();
    LedgerRecord record = ledger.find(key);
    boolean usable =
        record != null
            && (!record.deleted() || ledger.isLinked(key))
            && (record.isExpense() || line.isInstallment());
    return usable
        ? new Registered(
            MatchedBy.LINKED, key, OtherReadings.readsCardOf(line.facts(), ledger.cardsOf(key)))
        : Asked.of(AskReason.RESOLUTION_FAILED, List.of());
  }

  /** 이 요청에서 사용자의 답이나 대조로 처음 연결한 기록. */
  private Set<RecordKey> answeredRecords() {
    Set<RecordKey> records = new HashSet<>();
    outcomes.values().stream()
        .filter(Registered.class::isInstance)
        .map(Registered.class::cast)
        .filter(registered -> registered.matchedBy() == MatchedBy.LINKED)
        .forEach(registered -> records.add(registered.record()));
    return records;
  }

  // 5번
  private void findRepeated() {
    List<CardLine> compared =
        purchases.stream().filter(line -> !(outcomes.get(line) instanceof Skipped)).toList();
    Map<CardLine, List<CardLine>> found = new HashMap<>();
    for (CardLine line : remaining()) {
      List<CardLine> counterparts =
          compared.stream()
              .filter(other -> OtherReadings.isSamePurchase(line.facts(), other.facts()))
              .toList();
      boolean asked =
          line.facts().approvalNumber() == null
              ? line.ordinal() > 1 || !counterparts.isEmpty()
              : counterparts.stream().anyMatch(outcomes::containsKey);
      if (asked) {
        found.put(line, counterparts);
      }
    }
    repeated.putAll(found);
  }

  /** 되풀이된 줄의 결과를 정한다. 상대가 9번으로 빠지는지 아직 모르면 남겨 둔다. */
  private void settleRepeated(boolean isLast) {
    Map<CardLine, Outcome> settled = new HashMap<>();
    repeated.forEach(
        (line, counterparts) -> {
          boolean confirmed =
              line.ordinal() == 1
                  && counterparts.size() == 1
                  && line.facts().sameTime(counterparts.getFirst().facts());
          Outcome counterpart = confirmed ? outcomes.get(counterparts.getFirst()) : null;
          if (counterpart instanceof Cancelled cancelled) {
            settled.put(line, Cancelled.of(cancelled.status()));
          } else if (isLast) {
            settled.put(
                line, Asked.of(AskReason.REPEATED_ROW, recordsOfSamePurchase(line, counterparts)));
          }
        });
    outcomes.putAll(settled);
    settled.keySet().forEach(repeated::remove);
  }

  /** 같은 구매로 보이는 줄이 가리키는, 이미 저장된 기록. */
  private List<RecordKey> recordsOfSamePurchase(CardLine line, List<CardLine> counterparts) {
    List<CardLine> same = new ArrayList<>(counterparts);
    if (line.ordinal() > 1) {
      purchases.stream()
          .filter(other -> other.ordinal() != line.ordinal())
          .filter(other -> withoutOrdinal(other).equals(withoutOrdinal(line)))
          .forEach(same::add);
    }
    return same.stream()
        .map(outcomes::get)
        .filter(Registered.class::isInstance)
        .map(outcome -> ((Registered) outcome).record())
        .distinct()
        .toList();
  }

  private static String withoutOrdinal(CardLine line) {
    return line.number().substring(0, line.number().lastIndexOf(':'));
  }

  // 6번과 할부의 대조
  private void matchUnlinkedRecords() {
    Set<RecordKey> answered = answeredRecords();
    Map<CardLine, Candidates> found = new HashMap<>();
    Map<RecordKey, Integer> claims = new HashMap<>();
    for (CardLine line : remaining()) {
      Candidates candidates = unlinkedCandidates(line, answered);
      if (!candidates.records().isEmpty()) {
        found.put(line, candidates);
        candidates.records().forEach(record -> claims.merge(record, 1, Integer::sum));
      }
    }
    found.forEach((line, candidates) -> outcomes.put(line, unlinkedOutcome(candidates, claims)));
  }

  private Candidates unlinkedCandidates(CardLine line, Set<RecordKey> answered) {
    if (!line.isInstallment()) {
      return new Candidates(
          unlinked(line, CardRecordType.EXPENSE, answered, record -> isSameExpense(line, record)),
          false,
          line);
    }
    List<RecordKey> installments =
        unlinked(
            line, CardRecordType.INSTALLMENT, answered, record -> isSameInstallment(line, record));
    return installments.isEmpty()
        ? new Candidates(
            unlinked(line, CardRecordType.EXPENSE, answered, record -> isSameExpense(line, record)),
            true,
            line)
        : new Candidates(installments, false, line);
  }

  private List<RecordKey> unlinked(
      CardLine line,
      CardRecordType type,
      Set<RecordKey> answered,
      Predicate<LedgerRecord> condition) {
    return ledger.activeRecords(type).stream()
        .filter(condition)
        .map(LedgerRecord::key)
        .filter(key -> !ledger.isLinked(key) && !answered.contains(key))
        .filter(key -> closedPurchase(line, key) != ClosedPurchase.OTHER)
        .toList();
  }

  private Outcome unlinkedOutcome(Candidates candidates, Map<RecordKey, Integer> claims) {
    List<RecordKey> records = candidates.records();
    if (candidates.expenseForInstallment()) {
      return Asked.of(AskReason.INSTALLMENT_AS_EXPENSE, records);
    }
    if (records.size() > 1) {
      return Asked.of(AskReason.SEVERAL_RECORDS, records);
    }
    RecordKey record = records.getFirst();
    boolean ambiguous =
        claims.get(record) > 1
            || closedPurchase(candidates.line(), record) == ClosedPurchase.UNKNOWN;
    return ambiguous
        ? Asked.of(AskReason.SEVERAL_TRANSACTIONS, records)
        : new Registered(MatchedBy.LINKED, record, false);
  }

  private static boolean isSameExpense(CardLine line, LedgerRecord record) {
    return record.amount().compareTo(line.facts().amount()) == 0
        && isNear(line.facts().date(), record.date());
  }

  private static boolean isSameInstallment(CardLine line, LedgerRecord record) {
    YearMonth approved = YearMonth.from(line.facts().date());
    return record.amount().compareTo(line.facts().amount()) == 0
        && Objects.equals(record.installmentMonths(), line.installmentMonths())
        && !record.startMonth().isBefore(approved)
        && !record.startMonth().isAfter(approved.plusMonths(MAX_INSTALLMENT_START_DELAY_MONTHS));
  }

  /** 처리를 마친 취소의 기록이면, 그 취소의 원래 구매가 이 줄인지 승인번호로 본다. */
  private ClosedPurchase closedPurchase(CardLine line, RecordKey record) {
    List<CardFacts> closed =
        ledger.closedCancellations().stream()
            .filter(cancellation -> record.equals(cancellation.record()))
            .map(ClosedCancellation::facts)
            .toList();
    if (closed.isEmpty() || closed.stream().anyMatch(line.facts()::sameApproval)) {
      return ClosedPurchase.SAME_OR_NONE;
    }
    return closed.stream().anyMatch(line.facts()::differentApproval)
        ? ClosedPurchase.OTHER
        : ClosedPurchase.UNKNOWN;
  }

  // 7번
  private void matchByName() {
    Map<RecordKey, BigDecimal> linkedNow = new HashMap<>();
    outcomes.forEach(
        (line, outcome) -> {
          if (outcome instanceof Registered registered
              && registered.addsCard()
              && !registered.readsStoredCard()) {
            linkedNow.merge(registered.record(), line.facts().amount(), BigDecimal::add);
          }
        });
    List<LedgerRecord> open =
        ledger.activeRecords(CardRecordType.EXPENSE).stream()
            .filter(record -> !ledger.isCreatedByImport(record.key()))
            .filter(
                record ->
                    ledger
                            .linkedAmount(record.key())
                            .add(linkedNow.getOrDefault(record.key(), BigDecimal.ZERO))
                            .compareTo(record.amount())
                        < 0)
            .toList();
    for (CardLine line : remaining()) {
      List<RecordKey> candidates =
          line.isInstallment()
              ? List.of()
              : open.stream()
                  .filter(record -> isNear(line.facts().date(), record.date()))
                  .filter(record -> record.amount().compareTo(line.facts().amount()) != 0)
                  .filter(
                      record ->
                          MerchantName.isSimilar(line.facts().merchant(), record.description()))
                  .map(LedgerRecord::key)
                  .toList();
      if (!candidates.isEmpty()) {
        outcomes.put(line, Asked.of(AskReason.AMOUNT_DIFFERS, candidates));
      }
    }
  }

  // 8번
  private void matchScheduled() {
    for (CardLine line : remaining()) {
      if (line.isInstallment()) {
        continue;
      }
      CardFacts facts = line.facts();
      ledger.scheduledExpenses().stream()
          .filter(scheduled -> isScheduled(facts, scheduled))
          .min(
              Comparator.comparing(
                      (ScheduledExpense scheduled) ->
                          !MerchantName.isSimilar(facts.merchant(), scheduled.name()))
                  .thenComparing(scheduled -> daysBetween(facts.date(), scheduled.date()))
                  .thenComparing(ScheduledExpense::date)
                  .thenComparing(ScheduledExpense::name))
          .ifPresent(
              scheduled ->
                  outcomes.put(
                      line, new Asked(AskReason.RECURRING_SCHEDULED, List.of(), scheduled)));
    }
  }

  private static boolean isScheduled(CardFacts facts, ScheduledExpense scheduled) {
    boolean similar = MerchantName.isSimilar(facts.merchant(), scheduled.name());
    if (scheduled.awaitingConfirmation()) {
      return similar;
    }
    return isNear(facts.date(), scheduled.date())
        && (similar || facts.amount().compareTo(scheduled.amount()) == 0);
  }

  private static boolean isNear(LocalDate left, LocalDate right) {
    return daysBetween(left, right) <= MAX_DAY_DIFFERENCE;
  }

  private static long daysBetween(LocalDate left, LocalDate right) {
    return Math.abs(ChronoUnit.DAYS.between(left, right));
  }

  /**
   * @param expenseForInstallment 할부 구매에 맞는 할부가 없어 지출을 찾았다
   */
  private record Candidates(
      List<RecordKey> records, boolean expenseForInstallment, CardLine line) {}

  private enum ClosedPurchase {
    SAME_OR_NONE,
    OTHER,
    UNKNOWN
  }
}
