package com.bifos.accountbook.cardimport.application.classification;

import static org.assertj.core.api.Assertions.assertThat;

import com.bifos.accountbook.cardimport.domain.value.CardFacts;
import com.bifos.accountbook.cardimport.domain.value.CardRecordType;
import com.bifos.accountbook.cardimport.domain.value.ForeignAmount;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** 분류 테스트에 쓰는 메모리 가계부. 등록하면 분류 결과를 저장해 다음 요청이 보게 한다. */
class CardBook {

  private final List<StoredCard> cards = new ArrayList<>();
  private final List<ClosedCancellation> closed = new ArrayList<>();
  private final Map<RecordKey, LedgerRecord> records = new HashMap<>();
  private final List<RecordKey> recordOrder = new ArrayList<>();
  private final List<ScheduledExpense> scheduled = new ArrayList<>();
  private LocalDateTime now = LocalDateTime.of(2026, 12, 25, 9, 0);
  private int sequence;

  static Line purchase(int rowIndex) {
    return new Line(rowIndex, LineKind.PURCHASE);
  }

  static Line cancellation(int rowIndex) {
    return new Line(rowIndex, LineKind.CANCELLATION);
  }

  static Line cardBill(int rowIndex) {
    return new Line(rowIndex, LineKind.CARD_BILL);
  }

  static Resolution create() {
    return new Resolution(Resolution.Action.CREATE, null);
  }

  static Resolution link(RecordKey record) {
    return new Resolution(Resolution.Action.LINK, record);
  }

  static Resolution close(RecordKey record) {
    return new Resolution(Resolution.Action.CLOSE, record);
  }

  /** 사용자가 직접 적은 지출. */
  RecordKey expense(String date, long amount, String description) {
    tick();
    RecordKey key = nextKey(CardRecordType.EXPENSE);
    put(
        new LedgerRecord(
            key,
            LocalDate.parse(date),
            null,
            null,
            BigDecimal.valueOf(amount),
            description,
            BigDecimal.ZERO,
            false,
            now));
    return key;
  }

  /** 사용자가 직접 적은 할부. */
  RecordKey installment(String startMonth, int months, long total, String name) {
    tick();
    RecordKey key = nextKey(CardRecordType.INSTALLMENT);
    put(
        new LedgerRecord(
            key,
            null,
            YearMonth.parse(startMonth),
            months,
            BigDecimal.valueOf(total),
            name,
            BigDecimal.ZERO,
            false,
            now));
    return key;
  }

  void scheduled(String name, String date, long amount, boolean awaitingConfirmation) {
    scheduled.add(
        new ScheduledExpense(
            name, LocalDate.parse(date), BigDecimal.valueOf(amount), awaitingConfirmation));
  }

  void delete(RecordKey key) {
    LedgerRecord old = records.get(key);
    replace(old, old.date(), old.amount(), old.description(), old.refundAmount(), true);
  }

  void refund(RecordKey key, long amount) {
    LedgerRecord old = records.get(key);
    replace(
        old,
        old.date(),
        old.amount(),
        old.description(),
        BigDecimal.valueOf(amount),
        old.deleted());
  }

  void edit(RecordKey key, String date, String description) {
    LedgerRecord old = records.get(key);
    replace(
        old, LocalDate.parse(date), old.amount(), description, old.refundAmount(), old.deleted());
  }

  LedgerRecord record(RecordKey key) {
    return records.get(key);
  }

  int recordCount() {
    return records.size();
  }

  int closedCount() {
    return closed.size();
  }

  List<StoredCard> cards() {
    return cards;
  }

  /** 저장하지 않고 분류한다. 줄의 순서를 섞어도 결과가 같은지 함께 본다. */
  Result preview(Line... lines) {
    return classify(Map.of(), lines);
  }

  Result register(Line... lines) {
    return register(Map.of(), lines);
  }

  /** 분류하고 결과를 저장한다. 답은 줄 번호로 준다. */
  Result register(Map<Integer, Resolution> answers, Line... lines) {
    tick();
    Result result = classify(answers, lines);
    for (var classified : result.classification.lines()) {
      CardLine line = classified.line();
      if (classified.outcome() instanceof Outcome.New) {
        LedgerRecord created = LedgerRecord.createdBy(line);
        RecordKey key = nextKey(created.key().type());
        put(
            new LedgerRecord(
                key,
                created.date(),
                created.startMonth(),
                created.installmentMonths(),
                created.amount(),
                created.description(),
                created.refundAmount(),
                false,
                now));
        result.created.put(line.rowIndex(), key);
        cards.add(new StoredCard(line.number(), line.facts(), key, true, false, now));
      } else if (classified.outcome() instanceof Outcome.Registered registered
          && registered.addsCard()) {
        cards.add(
            new StoredCard(
                line.number(),
                line.facts(),
                registered.record(),
                false,
                registered.readsStoredCard(),
                now));
      }
    }
    result.classification.closings().forEach(this::save);
    return result;
  }

  private void save(Closing closing) {
    CardLine line = closing.line();
    if (closing.closedId() == null) {
      closed.add(
          new ClosedCancellation(
              (long) ++sequence, line.number(), line.facts(), closing.record(), now));
      return;
    }
    closed.replaceAll(
        old ->
            old.id().equals(closing.closedId())
                ? new ClosedCancellation(
                    old.id(),
                    closing.renumbers() ? line.number() : old.number(),
                    closing.renumbers() ? old.facts().filledFrom(line.facts()) : old.facts(),
                    closing.record(),
                    now)
                : old);
  }

  private Result classify(Map<Integer, Resolution> answers, Line... lines) {
    List<CardLine> numbered =
        TransactionNumbers.assign(Arrays.stream(lines).map(Line::toCardLine).toList());
    Map<String, Resolution> resolutions = new HashMap<>();
    numbered.stream()
        .filter(line -> answers.containsKey(line.rowIndex()))
        .forEach(line -> resolutions.put(line.number(), answers.get(line.rowIndex())));
    Ledger ledger =
        new Ledger(cards, closed, recordOrder.stream().map(records::get).toList(), scheduled);
    Classification classification =
        CardTransactionClassifier.classify(numbered, ledger, resolutions);
    assertThat(classification.lines()).hasSameSizeAs(numbered);
    assertThat(classification.lines()).allSatisfy(line -> assertThat(line.outcome()).isNotNull());

    Random random = new Random(7);
    for (int i = 0; i < 10; i++) {
      List<CardLine> shuffled = new ArrayList<>(numbered);
      Collections.shuffle(shuffled, random);
      assertThat(CardTransactionClassifier.classify(shuffled, ledger, resolutions))
          .as("줄의 순서가 분류를 바꾸지 않는다")
          .isEqualTo(classification);
    }
    return new Result(classification);
  }

  private void replace(
      LedgerRecord old,
      LocalDate date,
      BigDecimal amount,
      String description,
      BigDecimal refundAmount,
      boolean deleted) {
    records.put(
        old.key(),
        new LedgerRecord(
            old.key(),
            date,
            old.startMonth(),
            old.installmentMonths(),
            amount,
            description,
            refundAmount,
            deleted,
            old.createdAt()));
  }

  private void put(LedgerRecord record) {
    records.put(record.key(), record);
    recordOrder.add(record.key());
  }

  private RecordKey nextKey(CardRecordType type) {
    return RecordKey.existing(type, "record-" + ++sequence);
  }

  private void tick() {
    now = now.plusMinutes(1);
  }

  static final class Result {
    private final Classification classification;
    private final Map<Integer, RecordKey> created = new HashMap<>();

    private Result(Classification classification) {
      this.classification = classification;
    }

    Outcome of(int rowIndex) {
      return classification.lines().stream()
          .filter(line -> line.line().rowIndex() == rowIndex)
          .findFirst()
          .orElseThrow()
          .outcome();
    }

    RecordKey created(int rowIndex) {
      return created.get(rowIndex);
    }

    List<Closing> closings() {
      return classification.closings();
    }
  }

  /** 요청의 한 줄. 기본값은 12월 24일 예시카페 4,500원이다. */
  static final class Line {
    private final int rowIndex;
    private final LineKind kind;
    private String company = "lotte";
    private String approval;
    private LocalDate date = LocalDate.of(2026, 12, 24);
    private LocalTime time;
    private BigDecimal amount = BigDecimal.valueOf(4500);
    private ForeignAmount foreign;
    private String merchant = "예시카페";
    private String card;
    private Integer months;
    private YearMonth firstPaymentMonth;
    private boolean uncertain;

    private Line(int rowIndex, LineKind kind) {
      this.rowIndex = rowIndex;
      this.kind = kind;
    }

    Line company(String value) {
      company = value;
      return this;
    }

    Line approval(String value) {
      approval = value;
      return this;
    }

    Line on(String value) {
      date = LocalDate.parse(value);
      return this;
    }

    Line at(String value) {
      time = LocalTime.parse(value);
      return this;
    }

    Line won(long value) {
      amount = BigDecimal.valueOf(value);
      return this;
    }

    Line withoutWon() {
      amount = null;
      return this;
    }

    Line foreign(String currency, String value) {
      foreign = new ForeignAmount(currency, new BigDecimal(value));
      return this;
    }

    Line merchant(String value) {
      merchant = value;
      return this;
    }

    Line card(String value) {
      card = value;
      return this;
    }

    Line months(int value) {
      months = value;
      return this;
    }

    Line firstPaymentMonth(String value) {
      firstPaymentMonth = YearMonth.parse(value);
      return this;
    }

    Line uncertain() {
      uncertain = true;
      return this;
    }

    CardLine toCardLine() {
      return new CardLine(
          rowIndex,
          kind,
          new CardFacts(company, approval, card, date, time, amount, foreign, merchant),
          months,
          firstPaymentMonth,
          uncertain,
          null,
          1);
    }
  }
}
