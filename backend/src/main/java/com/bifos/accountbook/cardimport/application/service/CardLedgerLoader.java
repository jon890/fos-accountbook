package com.bifos.accountbook.cardimport.application.service;

import com.bifos.accountbook.cardimport.application.classification.CardLine;
import com.bifos.accountbook.cardimport.application.classification.ClosedCancellation;
import com.bifos.accountbook.cardimport.application.classification.Ledger;
import com.bifos.accountbook.cardimport.application.classification.LedgerRecord;
import com.bifos.accountbook.cardimport.application.classification.LineKind;
import com.bifos.accountbook.cardimport.application.classification.RecordKey;
import com.bifos.accountbook.cardimport.application.classification.Resolution;
import com.bifos.accountbook.cardimport.application.classification.ScheduledExpense;
import com.bifos.accountbook.cardimport.application.classification.StoredCard;
import com.bifos.accountbook.cardimport.domain.entity.CardCancellation;
import com.bifos.accountbook.cardimport.domain.entity.CardTransaction;
import com.bifos.accountbook.cardimport.domain.repository.CardCancellationRepository;
import com.bifos.accountbook.cardimport.domain.repository.CardTransactionRepository;
import com.bifos.accountbook.cardimport.domain.value.CardRecordType;
import com.bifos.accountbook.expense.application.dto.ExpenseRecord;
import com.bifos.accountbook.expense.application.service.ExpenseReconciliationService;
import com.bifos.accountbook.installment.application.dto.InstallmentRecord;
import com.bifos.accountbook.installment.application.service.InstallmentReconciliationService;
import com.bifos.accountbook.recurring.application.service.RecurringExpenseService;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 요청의 줄과 대조할 저장된 거래와 기록을 읽는다. 등록에서는 가족을 잠근 뒤에 부른다. */
@Component
@RequiredArgsConstructor
class CardLedgerLoader {

  /** 구매와 취소를 서로 찾는 기간. 분류의 기간 조건 가운데 가장 긴 값이다. */
  private static final int MAX_DAYS_BETWEEN_PURCHASE_AND_CANCELLATION = 90;

  /** 지출은 구매일과 하루 이내까지 대조한다. */
  private static final int MAX_EXPENSE_DAY_DIFFERENCE = 1;

  private final CardTransactionRepository cardTransactionRepository;
  private final CardCancellationRepository cardCancellationRepository;
  private final ExpenseReconciliationService expenseReconciliationService;
  private final InstallmentReconciliationService installmentReconciliationService;
  private final RecurringExpenseService recurringExpenseService;

  Ledger load(CustomUuid familyUuid, List<CardLine> lines, Collection<Resolution> resolutions) {
    List<CardLine> compared =
        lines.stream().filter(line -> line.kind() != LineKind.CARD_BILL).toList();
    if (compared.isEmpty()) {
      return new Ledger(List.of(), List.of(), List.of(), List.of());
    }
    List<LocalDate> dates = compared.stream().map(line -> line.facts().date()).sorted().toList();
    LocalDate searchFrom = dates.getFirst().minusDays(MAX_DAYS_BETWEEN_PURCHASE_AND_CANCELLATION);
    LocalDate last = dates.getLast();

    Map<Long, CardCancellation> closed = new TreeMap<>();
    addClosed(
        closed,
        cardCancellationRepository.findAllByFamilyUuidAndDateBetween(
            familyUuid,
            dates.getFirst(),
            last.plusDays(MAX_DAYS_BETWEEN_PURCHASE_AND_CANCELLATION)));
    Map<Long, CardTransaction> cards = new TreeMap<>();
    addCards(
        cards,
        cardTransactionRepository.findAllByFamilyUuidAndDateBetween(familyUuid, searchFrom, last));
    // 승인번호가 같은 원래 구매는 기간과 관계없이 찾는다
    addCards(
        cards,
        cardTransactionRepository.findAllByFamilyUuidAndApprovalNumberIn(
            familyUuid, cancelledApprovals(compared, closed.values())));

    List<ExpenseRecord> expenses =
        expenseReconciliationService.findRecords(
            familyUuid,
            searchFrom,
            last.plusDays(MAX_EXPENSE_DAY_DIFFERENCE),
            referencedExpenses(cards.values(), closed.values(), resolutions));
    List<InstallmentRecord> installments = installmentReconciliationService.findRecords(familyUuid);

    // 기록마다 연결된 거래와 끝낸 취소를 빠짐없이 봐야 연결 여부와 금액을 알 수 있다
    Map<CardRecordType, List<CustomUuid>> recordUuids =
        Map.of(
            CardRecordType.EXPENSE, expenses.stream().map(ExpenseRecord::uuid).toList(),
            CardRecordType.INSTALLMENT,
                installments.stream().map(InstallmentRecord::uuid).toList());
    recordUuids.forEach(
        (type, uuids) -> {
          addCards(
              cards,
              cardTransactionRepository.findAllByFamilyUuidAndRecordIn(familyUuid, type, uuids));
          addClosed(
              closed,
              cardCancellationRepository.findAllByFamilyUuidAndRecordIn(familyUuid, type, uuids));
        });

    List<StoredCard> storedCards = cards.values().stream().map(CardLedgerLoader::toCard).toList();
    return new Ledger(
        storedCards,
        closed.values().stream().map(CardLedgerLoader::toClosed).toList(),
        toRecords(expenses, installments, storedCards),
        recurringExpenseService.findUpcoming(familyUuid).stream()
            .map(
                item ->
                    new ScheduledExpense(
                        item.name(), item.dueDate(), item.amount(), item.awaitingConfirmation()))
            .toList());
  }

  private static void addCards(Map<Long, CardTransaction> cards, List<CardTransaction> found) {
    found.forEach(card -> cards.put(card.getId(), card));
  }

  private static void addClosed(Map<Long, CardCancellation> closed, List<CardCancellation> found) {
    found.forEach(cancellation -> closed.put(cancellation.getId(), cancellation));
  }

  private static Set<String> cancelledApprovals(
      List<CardLine> lines, Collection<CardCancellation> closed) {
    Set<String> approvals = new HashSet<>();
    lines.stream()
        .filter(line -> line.kind() == LineKind.CANCELLATION)
        .map(line -> line.facts().approvalNumber())
        .forEach(approvals::add);
    closed.stream().map(CardCancellation::getApprovalNumber).forEach(approvals::add);
    approvals.remove(null);
    return approvals;
  }

  private static Set<CustomUuid> referencedExpenses(
      Collection<CardTransaction> cards,
      Collection<CardCancellation> closed,
      Collection<Resolution> resolutions) {
    Set<CustomUuid> uuids = new HashSet<>();
    Stream.of(
            cards.stream()
                .map(
                    card ->
                        RecordKey.existing(card.getRecordType(), card.getRecordUuid().getValue())),
            closed.stream().map(CardLedgerLoader::recordOf),
            resolutions.stream().map(Resolution::record))
        .flatMap(stream -> stream)
        .filter(Objects::nonNull)
        .filter(key -> key.type() == CardRecordType.EXPENSE)
        .forEach(key -> uuids.add(CustomUuid.from(key.uuid())));
    return uuids;
  }

  private static List<LedgerRecord> toRecords(
      List<ExpenseRecord> expenses, List<InstallmentRecord> installments, List<StoredCard> cards) {
    // 가져오기가 만든 기록은 거래를 저장한 시각을 쓴다. 같은 요청에서 끝낸 취소보다 늦은 것으로 보지 않게 한다
    Map<RecordKey, LocalDateTime> importedAt = new HashMap<>();
    cards.stream()
        .filter(StoredCard::createdRecord)
        .forEach(card -> importedAt.put(card.record(), card.createdAt()));

    Map<RecordKey, LedgerRecord> records = new LinkedHashMap<>();
    for (ExpenseRecord expense : expenses) {
      RecordKey key = RecordKey.existing(CardRecordType.EXPENSE, expense.uuid().getValue());
      records.put(
          key,
          new LedgerRecord(
              key,
              expense.date(),
              null,
              null,
              expense.amount(),
              expense.description(),
              expense.refundAmount(),
              expense.deleted(),
              importedAt.getOrDefault(key, expense.createdAt())));
    }
    for (InstallmentRecord installment : installments) {
      RecordKey key = RecordKey.existing(CardRecordType.INSTALLMENT, installment.uuid().getValue());
      records.put(
          key,
          new LedgerRecord(
              key,
              null,
              installment.startMonth(),
              installment.installmentMonths(),
              installment.totalAmount(),
              installment.name(),
              BigDecimal.ZERO,
              installment.deleted(),
              importedAt.getOrDefault(key, installment.createdAt())));
    }
    return new ArrayList<>(records.values());
  }

  private static StoredCard toCard(CardTransaction card) {
    return new StoredCard(
        card.getTransactionNumber(),
        card.facts(),
        RecordKey.existing(card.getRecordType(), card.getRecordUuid().getValue()),
        card.isCreatedRecord(),
        card.isOtherReading(),
        card.getCreatedAt());
  }

  private static ClosedCancellation toClosed(CardCancellation cancellation) {
    return new ClosedCancellation(
        cancellation.getId(),
        cancellation.getTransactionNumber(),
        cancellation.facts(),
        recordOf(cancellation),
        cancellation.getClosedAt());
  }

  private static RecordKey recordOf(CardCancellation cancellation) {
    return cancellation.getRecordUuid() == null
        ? null
        : RecordKey.existing(cancellation.getRecordType(), cancellation.getRecordUuid().getValue());
  }
}
