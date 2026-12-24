package com.bifos.accountbook.cardimport.application.service;

import com.bifos.accountbook.cardimport.application.classification.CardLine;
import com.bifos.accountbook.cardimport.application.classification.CardTransactionClassifier;
import com.bifos.accountbook.cardimport.application.classification.Classification;
import com.bifos.accountbook.cardimport.application.classification.Classification.ClassifiedLine;
import com.bifos.accountbook.cardimport.application.classification.Closing;
import com.bifos.accountbook.cardimport.application.classification.Ledger;
import com.bifos.accountbook.cardimport.application.classification.Outcome;
import com.bifos.accountbook.cardimport.application.classification.RecordKey;
import com.bifos.accountbook.cardimport.application.classification.RecordText;
import com.bifos.accountbook.cardimport.application.classification.Resolution;
import com.bifos.accountbook.cardimport.application.dto.CardTransactionsResponse;
import com.bifos.accountbook.cardimport.application.dto.PreviewCardTransactionsRequest;
import com.bifos.accountbook.cardimport.application.dto.RegisterCardTransactionsRequest;
import com.bifos.accountbook.cardimport.application.service.ParsedCardTransactions.Choice;
import com.bifos.accountbook.cardimport.domain.entity.CardCancellation;
import com.bifos.accountbook.cardimport.domain.entity.CardTransaction;
import com.bifos.accountbook.cardimport.domain.repository.CardCancellationRepository;
import com.bifos.accountbook.cardimport.domain.repository.CardTransactionRepository;
import com.bifos.accountbook.cardimport.domain.value.CardFacts;
import com.bifos.accountbook.cardimport.domain.value.CardRecordType;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.expense.application.service.ExpenseReconciliationService;
import com.bifos.accountbook.family.application.access.FamilyUuid;
import com.bifos.accountbook.family.application.access.FamilyValidationService;
import com.bifos.accountbook.family.application.access.UserUuid;
import com.bifos.accountbook.family.application.access.ValidateFamilyAccess;
import com.bifos.accountbook.family.application.service.ExpenseHistoryClock;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.installment.application.service.InstallmentReconciliationService;
import com.bifos.accountbook.paymentmethod.application.dto.AddPaymentMethodResponse;
import com.bifos.accountbook.paymentmethod.application.dto.PaymentMethodRequest;
import com.bifos.accountbook.paymentmethod.application.dto.PlannedPaymentMethod;
import com.bifos.accountbook.paymentmethod.application.service.PaymentMethodService;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 카드사 화면에서 읽은 거래를 가계부와 대조해 미리 보이거나 등록한다. 권한은 가족 구성원 누구나다.
 *
 * <p>로그에는 가족 UUID 와 분류별 건수만 남긴다. 거래 번호, 가맹점, 금액은 남기지 않는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CardTransactionService {

  /** 시각을 모르는 거래의 지출 시각. */
  private static final LocalTime DEFAULT_TIME = LocalTime.NOON;

  private final CardTransactionRequestParser parser;
  private final CardLedgerLoader ledgerLoader;
  private final CardTransactionRepository cardTransactionRepository;
  private final CardCancellationRepository cardCancellationRepository;
  private final ExpenseReconciliationService expenseReconciliationService;
  private final InstallmentReconciliationService installmentReconciliationService;
  private final PaymentMethodService paymentMethodService;
  private final CategoryRepository categoryRepository;
  private final FamilyValidationService familyValidationService;
  private final ExpenseHistoryClock expenseHistoryClock;

  /** 등록하면 어떻게 될지 알려 준다. 잠그지 않고 아무것도 저장하지 않는다. */
  @ValidateFamilyAccess
  public CardTransactionsResponse preview(
      @UserUuid CustomUuid userUuid,
      @FamilyUuid CustomUuid familyUuid,
      PreviewCardTransactionsRequest request) {
    ParsedCardTransactions parsed = parser.parse(request);
    Ledger ledger = ledgerLoader.load(familyUuid, parsed.lines(), List.of());
    Classification classification =
        CardTransactionClassifier.classify(parsed.lines(), ledger, Map.of());

    List<CardLine> newLines = newLines(classification);
    Map<Integer, ChosenCategory> categories = chooseCategories(familyUuid, newLines, parsed);
    Map<String, PlannedPaymentMethod> paymentMethods =
        paymentMethodService.planPaymentMethods(familyUuid, paymentMethodNames(newLines, parsed));
    Map<Integer, RecordedTransaction> recorded = new HashMap<>();
    for (CardLine line : newLines) {
      ChosenCategory category = categories.get(line.rowIndex());
      String name = paymentMethodName(line, parsed);
      PlannedPaymentMethod paymentMethod = name == null ? null : paymentMethods.get(name);
      recorded.put(
          line.rowIndex(),
          line.isInstallment()
              ? new RecordedTransaction(null, null, false, null)
              : new RecordedTransaction(
                  null,
                  category.name(),
                  category.defaulted(),
                  paymentMethod == null ? null : paymentMethod.name()));
    }
    return respond(
        familyUuid,
        false,
        classification,
        ledger,
        recorded,
        paymentMethods.values().stream()
            .filter(PlannedPaymentMethod::created)
            .map(PlannedPaymentMethod::name)
            .toList());
  }

  /**
   * 거래를 대조해 등록한다. 한 건이라도 저장하지 못하면 모두 되돌린다. 같은 요청을 다시 보내도 한 번만 저장된다.
   *
   * <p>가족 잠금이 트랜잭션의 첫 조회여야 해서 권한을 먼저 조회하는 {@link ValidateFamilyAccess} 를 쓰지 않는다. 격리 수준이 READ
   * COMMITTED 인 이유는 {@link PaymentMethodService} 와 같다.
   *
   * @throws BusinessException 같은 거래 번호가 이미 저장돼 있으면 CARD_TRANSACTION_CONFLICT
   */
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public CardTransactionsResponse register(
      CustomUuid userUuid, CustomUuid familyUuid, RegisterCardTransactionsRequest request) {
    ParsedCardTransactions parsed = parser.parse(request);
    LocalDateTime savedAt = expenseHistoryClock.beginWrite(familyUuid);
    Family family = familyValidationService.validateAndGetFamily(userUuid, familyUuid);
    Ledger ledger = ledgerLoader.load(familyUuid, parsed.lines(), parsed.resolutions().values());
    requireClosedRecordsInFamily(parsed.resolutions(), ledger);
    Classification classification =
        CardTransactionClassifier.classify(parsed.lines(), ledger, parsed.resolutions());

    List<CardLine> newLines = newLines(classification);
    Map<Integer, ChosenCategory> categories = chooseCategories(familyUuid, newLines, parsed);
    Map<String, AddPaymentMethodResponse> paymentMethods = new LinkedHashMap<>();
    paymentMethodNames(newLines, parsed)
        .forEach(
            name ->
                paymentMethods.put(
                    name,
                    paymentMethodService.addPaymentMethod(
                        userUuid, familyUuid, new PaymentMethodRequest(name))));

    CardTransaction.CardTransactionBuilder base =
        CardTransaction.builder().familyUuid(familyUuid).userUuid(userUuid).createdAt(savedAt);
    Map<Integer, RecordedTransaction> recorded = new HashMap<>();
    try {
      for (ClassifiedLine classified : classification.lines()) {
        CardLine line = classified.line();
        if (classified.outcome() instanceof Outcome.New) {
          RecordedTransaction created =
              line.isInstallment()
                  ? createInstallment(familyUuid, userUuid, line)
                  : createExpense(
                      family,
                      userUuid,
                      line,
                      categories.get(line.rowIndex()),
                      paymentMethods.get(paymentMethodName(line, parsed)));
          recorded.put(line.rowIndex(), created);
          saveCard(base, line, RecordKey.createdBy(line).type(), created.uuid(), true, false);
        } else if (classified.outcome() instanceof Outcome.Registered registered
            && registered.addsCard()) {
          RecordKey record = registered.record();
          saveCard(base, line, record.type(), record.uuid(), false, registered.readsStoredCard());
        }
      }
      classification
          .closings()
          .forEach(closing -> saveClosing(closing, familyUuid, userUuid, savedAt));
    } catch (DataIntegrityViolationException e) {
      // 가족 잠금이 막지 못한 겹침의 마지막 방어다. DB 메시지에 거래 번호가 들어 있어 원인으로 이어 붙이지 않는다
      throw new BusinessException(ErrorCode.CARD_TRANSACTION_CONFLICT)
          .addParameter("familyUuid", familyUuid.getValue());
    }
    return respond(
        familyUuid,
        true,
        classification,
        ledger,
        recorded,
        paymentMethods.values().stream()
            .filter(AddPaymentMethodResponse::isCreated)
            .map(AddPaymentMethodResponse::getName)
            .toList());
  }

  private static CardTransactionsResponse respond(
      CustomUuid familyUuid,
      boolean applied,
      Classification classification,
      Ledger ledger,
      Map<Integer, RecordedTransaction> recorded,
      List<String> newPaymentMethods) {
    CardTransactionsResponse response =
        CardTransactionsResponseFactory.create(
            familyUuid.getValue(), applied, classification, ledger, recorded, newPaymentMethods);
    log.info(
        "Card transactions classified. familyUuid={}, applied={}, new={}, alreadyRegistered={},"
            + " possibleMatches={}, cancellations={}, skipped={}, closed={}",
        familyUuid.getValue(),
        applied,
        response.newTransactions().size(),
        response.alreadyRegistered().size(),
        response.possibleMatches().size(),
        response.cancellations().size(),
        response.skipped().size(),
        classification.closings().size());
    return response;
  }

  /** 취소를 끝낼 때 고른 기록은 이 가족의 것이어야 한다. 구매를 연결할 기록은 분류가 확인해 다시 묻는다. */
  private static void requireClosedRecordsInFamily(
      Map<String, Resolution> resolutions, Ledger ledger) {
    boolean unknown =
        resolutions.values().stream()
            .filter(resolution -> resolution.action() == Resolution.Action.CLOSE)
            .anyMatch(
                resolution ->
                    resolution.record() != null && ledger.find(resolution.record()) == null);
    if (unknown) {
      throw new BusinessException(
          ErrorCode.INVALID_INPUT_VALUE, "resolutions.recordUuid: 이 가족의 기록이 아닙니다");
    }
  }

  private static List<CardLine> newLines(Classification classification) {
    return classification.lines().stream()
        .filter(line -> line.outcome() instanceof Outcome.New)
        .map(ClassifiedLine::line)
        .toList();
  }

  private static List<String> paymentMethodNames(
      List<CardLine> newLines, ParsedCardTransactions parsed) {
    return newLines.stream()
        .map(line -> paymentMethodName(line, parsed))
        .filter(name -> name != null)
        .distinct()
        .toList();
  }

  /** 할부에는 결제수단이 없다. */
  private static String paymentMethodName(CardLine line, ParsedCardTransactions parsed) {
    return line.isInstallment() ? null : parsed.choices().get(line.rowIndex()).paymentMethodName();
  }

  /** 새 지출의 카테고리를 캐시가 아니라 DB 에서 확인한다. 고르지 않았거나 그 사이 지워졌으면 기본 지출 카테고리를 쓴다. */
  private Map<Integer, ChosenCategory> chooseCategories(
      CustomUuid familyUuid, List<CardLine> newLines, ParsedCardTransactions parsed) {
    List<CardLine> expenses = newLines.stream().filter(line -> !line.isInstallment()).toList();
    if (expenses.isEmpty()) {
      return Map.of();
    }
    Map<CustomUuid, Category> active =
        expenses.stream()
            .map(line -> parsed.choices().get(line.rowIndex()).categoryUuid())
            .filter(Objects::nonNull)
            .distinct()
            .flatMap(uuid -> categoryRepository.findActiveByUuid(uuid).stream())
            .filter(category -> category.getFamilyUuid().equals(familyUuid))
            .filter(category -> category.getType() == CategoryType.EXPENSE)
            .collect(Collectors.toMap(Category::getUuid, Function.identity()));
    Category defaultCategory =
        categoryRepository
            .getDefaultCategoryByFamily(familyUuid, CategoryType.EXPENSE)
            .orElseThrow(() -> new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));
    Map<Integer, ChosenCategory> chosen = new HashMap<>();
    for (CardLine line : expenses) {
      Choice choice = parsed.choices().get(line.rowIndex());
      Category category = active.get(choice.categoryUuid());
      chosen.put(
          line.rowIndex(),
          category == null
              ? new ChosenCategory(defaultCategory.getUuid(), defaultCategory.getName(), true)
              : new ChosenCategory(category.getUuid(), category.getName(), false));
    }
    return chosen;
  }

  private RecordedTransaction createExpense(
      Family family,
      CustomUuid userUuid,
      CardLine line,
      ChosenCategory category,
      AddPaymentMethodResponse paymentMethod) {
    CardFacts facts = line.facts();
    CustomUuid uuid =
        expenseReconciliationService.create(
            family,
            userUuid,
            category.uuid(),
            paymentMethod == null ? null : CustomUuid.from(paymentMethod.getUuid()),
            facts.amount(),
            RecordText.of(line),
            facts.date().atTime(facts.time() == null ? DEFAULT_TIME : facts.time()));
    return new RecordedTransaction(
        uuid.getValue(),
        category.name(),
        category.defaulted(),
        paymentMethod == null ? null : paymentMethod.getName());
  }

  private RecordedTransaction createInstallment(
      CustomUuid familyUuid, CustomUuid userUuid, CardLine line) {
    CustomUuid uuid =
        installmentReconciliationService.create(
            familyUuid,
            userUuid,
            RecordText.of(line),
            line.facts().amount(),
            line.installmentMonths(),
            line.startMonth());
    return new RecordedTransaction(uuid.getValue(), null, false, null);
  }

  private void saveCard(
      CardTransaction.CardTransactionBuilder base,
      CardLine line,
      CardRecordType recordType,
      String recordUuid,
      boolean createdRecord,
      boolean otherReading) {
    CardFacts facts = line.facts();
    boolean foreign = facts.foreignAmount() != null;
    cardTransactionRepository.save(
        base.transactionNumber(line.number())
            .cardCompany(facts.cardCompany())
            .approvalNumber(facts.approvalNumber())
            .cardRef(facts.cardRef())
            .transactionDate(facts.date())
            .transactionTime(facts.time())
            .amount(facts.amount())
            .foreignCurrency(foreign ? facts.foreignAmount().currency() : null)
            .foreignAmount(foreign ? facts.foreignAmount().amount() : null)
            .merchant(facts.merchant())
            .recordType(recordType)
            .recordUuid(CustomUuid.from(recordUuid))
            .createdRecord(createdRecord)
            .otherReading(otherReading)
            .build());
  }

  private void saveClosing(
      Closing closing, CustomUuid familyUuid, CustomUuid userUuid, LocalDateTime closedAt) {
    CardLine line = closing.line();
    CardRecordType recordType = closing.record() == null ? null : closing.record().type();
    CustomUuid recordUuid =
        closing.record() == null ? null : CustomUuid.from(closing.record().uuid());
    if (closing.closedId() != null) {
      CardCancellation closed =
          cardCancellationRepository.findById(closing.closedId()).orElseThrow();
      closed.closeAgain(userUuid, recordType, recordUuid, closedAt);
      if (closing.renumbers()) {
        closed.readAgain(line.number(), line.facts());
      }
      cardCancellationRepository.saveAndFlush(closed);
      return;
    }
    CardFacts facts = line.facts();
    boolean foreign = facts.foreignAmount() != null;
    cardCancellationRepository.saveAndFlush(
        CardCancellation.builder()
            .familyUuid(familyUuid)
            .userUuid(userUuid)
            .transactionNumber(line.number())
            .cardCompany(facts.cardCompany())
            .approvalNumber(facts.approvalNumber())
            .cardRef(facts.cardRef())
            .cancellationDate(facts.date())
            .cancellationTime(facts.time())
            .amount(facts.amount())
            .foreignCurrency(foreign ? facts.foreignAmount().currency() : null)
            .foreignAmount(foreign ? facts.foreignAmount().amount() : null)
            .merchant(facts.merchant())
            .recordType(recordType)
            .recordUuid(recordUuid)
            .closedAt(closedAt)
            .createdAt(closedAt)
            .build());
  }

  private record ChosenCategory(CustomUuid uuid, String name, boolean defaulted) {}
}
