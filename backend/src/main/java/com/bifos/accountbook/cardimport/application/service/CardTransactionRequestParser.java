package com.bifos.accountbook.cardimport.application.service;

import com.bifos.accountbook.cardimport.application.classification.CardLine;
import com.bifos.accountbook.cardimport.application.classification.LineKind;
import com.bifos.accountbook.cardimport.application.classification.RecordKey;
import com.bifos.accountbook.cardimport.application.classification.Resolution;
import com.bifos.accountbook.cardimport.application.classification.TransactionNumbers;
import com.bifos.accountbook.cardimport.application.dto.CardTransactionLine;
import com.bifos.accountbook.cardimport.application.dto.CardTransactionLine.ForeignAmountRequest;
import com.bifos.accountbook.cardimport.application.dto.PreviewCardTransactionsRequest;
import com.bifos.accountbook.cardimport.application.dto.RegisterCardTransactionsRequest;
import com.bifos.accountbook.cardimport.application.dto.RegisterCardTransactionsRequest.ResolutionRequest;
import com.bifos.accountbook.cardimport.application.service.ParsedCardTransactions.Choice;
import com.bifos.accountbook.cardimport.domain.value.CardCompany;
import com.bifos.accountbook.cardimport.domain.value.CardFacts;
import com.bifos.accountbook.cardimport.domain.value.CardRecordType;
import com.bifos.accountbook.cardimport.domain.value.ForeignAmount;
import com.bifos.accountbook.paymentmethod.domain.value.PaymentMethodName;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.utils.BusinessTime;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 요청의 규칙을 확인하고 거래 번호를 붙인다. 규칙을 어기면 요청 전체를 거절하며, 오류에 거절한 값을 담지 않는다. */
@Component
@RequiredArgsConstructor
class CardTransactionRequestParser {

  private static final int MAX_TRANSACTIONS = 100;
  private static final int MAX_MERCHANT_LENGTH = 200;
  private static final int MIN_INSTALLMENT_MONTHS = 2;
  private static final int MAX_INSTALLMENT_MONTHS = 60;
  private static final int MAX_FOREIGN_SCALE = 3;
  private static final BigDecimal MAX_AMOUNT = new BigDecimal("9999999999");
  private static final BigDecimal MAX_FOREIGN_AMOUNT = new BigDecimal("9999999999.999");
  private static final BigDecimal MAX_ROW_INDEX = BigDecimal.valueOf(Integer.MAX_VALUE);

  /** 이보다 앞선 날짜는 잘못 읽은 값으로 본다. */
  private static final LocalDate EARLIEST_DATE = LocalDate.of(2000, 1, 1);

  private static final Pattern APPROVAL_NUMBER = Pattern.compile("[A-Za-z0-9]{4,12}");
  private static final Pattern CARD_REF = Pattern.compile("[0-9*]{4}");
  private static final Pattern CURRENCY = Pattern.compile("[A-Z]{3}");
  private static final Pattern DATE = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");
  private static final Pattern TIME = Pattern.compile("[0-9]{2}:[0-9]{2}");
  private static final Pattern MONTH = Pattern.compile("[0-9]{4}-[0-9]{2}");
  private static final Pattern UUID =
      Pattern.compile("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}");

  private static final Map<String, LineKind> KINDS =
      Map.of(
          "purchase", LineKind.PURCHASE,
          "cancellation", LineKind.CANCELLATION,
          "card_bill", LineKind.CARD_BILL);
  private static final Map<String, Resolution.Action> ACTIONS =
      Map.of(
          "create", Resolution.Action.CREATE,
          "link", Resolution.Action.LINK,
          "close", Resolution.Action.CLOSE);
  private static final Map<String, CardRecordType> RECORD_TYPES =
      Arrays.stream(CardRecordType.values())
          .collect(Collectors.toMap(CardRecordType::apiValue, Function.identity()));

  private final Clock clock;

  ParsedCardTransactions parse(PreviewCardTransactionsRequest request) {
    return parse(request.getCardCompany(), request.getTransactions(), List.of());
  }

  ParsedCardTransactions parse(RegisterCardTransactionsRequest request) {
    return parse(
        request.getCardCompany(),
        request.getTransactions(),
        request.getResolutions() == null ? List.of() : request.getResolutions());
  }

  private ParsedCardTransactions parse(
      String cardCompany,
      List<CardTransactionLine> transactions,
      List<ResolutionRequest> resolutions) {
    CardCompany company =
        CardCompany.fromCode(cardCompany)
            .orElseThrow(() -> invalid("cardCompany", "지원하지 않는 카드사입니다"));
    if (transactions == null || transactions.isEmpty() || transactions.size() > MAX_TRANSACTIONS) {
      throw invalid("transactions", "1~" + MAX_TRANSACTIONS + "건이어야 합니다");
    }
    LocalDate today = LocalDate.now(clock.withZone(BusinessTime.ZONE));
    List<CardLine> lines = new ArrayList<>();
    Map<Integer, Choice> choices = new HashMap<>();
    for (CardTransactionLine transaction : transactions) {
      require(transaction != null, "transactions", "빈 줄이 있습니다");
      CardLine line = parseLine(transaction, company, today);
      Choice choice =
          new Choice(
              parseUuid(transaction.getCategoryUuid(), "categoryUuid"),
              parsePaymentMethodName(transaction.getPaymentMethodName()));
      require(choices.put(line.rowIndex(), choice) == null, "rowIndex", "요청 안에서 겹치지 않아야 합니다");
      lines.add(line);
    }
    List<CardLine> numbered = TransactionNumbers.assign(lines);
    return new ParsedCardTransactions(numbered, choices, parseResolutions(resolutions, numbered));
  }

  private static CardLine parseLine(
      CardTransactionLine transaction, CardCompany company, LocalDate today) {
    LocalDate date = parseTemporal(transaction.getDate(), DATE, LocalDate::parse, "date");
    require(date != null, "date", "필수입니다");
    require(!date.isAfter(today), "date", "오늘보다 뒤일 수 없습니다");
    require(!date.isBefore(EARLIEST_DATE), "date", "너무 오래된 날짜입니다");
    BigDecimal amount = transaction.getAmount();
    if (amount != null) {
      requireWhole(amount, BigDecimal.ONE, MAX_AMOUNT, "amount");
    }
    BigDecimal months = transaction.getInstallmentMonths();
    if (months != null) {
      requireWhole(
          months,
          BigDecimal.valueOf(MIN_INSTALLMENT_MONTHS),
          BigDecimal.valueOf(MAX_INSTALLMENT_MONTHS),
          "installmentMonths");
      // 월 납부액이 0원인 할부를 만들지 않는다 (ADR-B27)
      require(amount == null || amount.compareTo(months) >= 0, "amount", "할부 개월 수 이상이어야 합니다");
    }
    YearMonth firstPaymentMonth =
        parseTemporal(
            transaction.getFirstPaymentMonth(), MONTH, YearMonth::parse, "firstPaymentMonth");
    require(firstPaymentMonth == null || months != null, "firstPaymentMonth", "할부에만 쓸 수 있습니다");
    BigDecimal rowIndex = transaction.getRowIndex();
    require(rowIndex != null, "rowIndex", "필수입니다");
    requireWhole(rowIndex, BigDecimal.ONE, MAX_ROW_INDEX, "rowIndex");

    CardFacts facts =
        new CardFacts(
            company.code(),
            parseApprovalNumber(transaction.getApprovalNumber()),
            parseText(transaction.getCardRef(), CARD_REF, "cardRef", "숫자나 * 네 자리여야 합니다"),
            date,
            parseTemporal(transaction.getTime(), TIME, LocalTime::parse, "time"),
            amount == null ? null : amount.setScale(0),
            parseForeignAmount(transaction.getForeignAmount()),
            parseMerchant(transaction.getMerchant()));
    return new CardLine(
        rowIndex.intValueExact(),
        lookUp(KINDS, transaction.getKind(), "kind"),
        facts,
        months == null ? null : months.intValueExact(),
        firstPaymentMonth,
        Boolean.TRUE.equals(transaction.getUncertain()),
        null,
        1);
  }

  private static Map<String, Resolution> parseResolutions(
      List<ResolutionRequest> requests, List<CardLine> lines) {
    Map<String, LineKind> kinds = new HashMap<>();
    lines.stream()
        .filter(line -> line.number() != null)
        .forEach(line -> kinds.put(line.number(), line.kind()));
    Map<String, Resolution> resolutions = new HashMap<>();
    for (ResolutionRequest request : requests) {
      require(request != null, "resolutions", "빈 답이 있습니다");
      LineKind kind = kinds.get(request.getTransactionNumber());
      require(kind != null, "resolutions.transactionNumber", "요청에 없는 거래 번호입니다");
      require(
          Boolean.TRUE.equals(request.getConfirmed()), "resolutions.confirmed", "사용자의 확인이 필요합니다");
      Resolution resolution = parseResolution(request);
      require(
          (kind == LineKind.CANCELLATION) == (resolution.action() == Resolution.Action.CLOSE),
          "resolutions.action",
          "구매에는 create 와 link, 취소에는 close 만 쓸 수 있습니다");
      require(
          resolutions.put(request.getTransactionNumber(), resolution) == null,
          "resolutions.transactionNumber",
          "거래마다 답은 하나여야 합니다");
    }
    return resolutions;
  }

  private static Resolution parseResolution(ResolutionRequest request) {
    Resolution.Action action = lookUp(ACTIONS, request.getAction(), "resolutions.action");
    CustomUuid uuid = parseUuid(request.getRecordUuid(), "resolutions.recordUuid");
    require(
        (request.getRecordType() == null) == (uuid == null),
        "resolutions.recordUuid",
        "recordType 과 함께 보내야 합니다");
    require(
        action != Resolution.Action.LINK || uuid != null,
        "resolutions.recordUuid",
        "link 에는 필수입니다");
    require(
        action != Resolution.Action.CREATE || uuid == null,
        "resolutions.recordUuid",
        "create 에는 쓰지 않습니다");
    return new Resolution(
        action,
        uuid == null
            ? null
            : RecordKey.existing(
                lookUp(RECORD_TYPES, request.getRecordType(), "resolutions.recordType"),
                uuid.getValue()));
  }

  private static String parseApprovalNumber(String value) {
    String approvalNumber =
        parseText(value, APPROVAL_NUMBER, "approvalNumber", "영문과 숫자 4~12자여야 합니다");
    return approvalNumber == null ? null : approvalNumber.toUpperCase(Locale.ROOT);
  }

  private static String parseMerchant(String value) {
    String merchant = value == null ? "" : value.strip();
    require(
        !merchant.isEmpty() && merchant.codePointCount(0, merchant.length()) <= MAX_MERCHANT_LENGTH,
        "merchant",
        "1~" + MAX_MERCHANT_LENGTH + "자여야 합니다");
    return merchant;
  }

  private static String parsePaymentMethodName(String value) {
    return value == null ? null : PaymentMethodName.from(value).value();
  }

  private static ForeignAmount parseForeignAmount(ForeignAmountRequest request) {
    if (request == null) {
      return null;
    }
    BigDecimal amount = request.getAmount();
    require(
        parseText(request.getCurrency(), CURRENCY, "foreignAmount.currency", "대문자 세 글자여야 합니다")
            != null,
        "foreignAmount.currency",
        "필수입니다");
    require(
        amount != null
            && amount.signum() > 0
            && amount.compareTo(MAX_FOREIGN_AMOUNT) <= 0
            && amount.stripTrailingZeros().scale() <= MAX_FOREIGN_SCALE,
        "foreignAmount.amount",
        "소수점 아래 " + MAX_FOREIGN_SCALE + "자리까지의 양수여야 합니다");
    return new ForeignAmount(request.getCurrency(), amount);
  }

  private static CustomUuid parseUuid(String value, String field) {
    String uuid = parseText(value, UUID, field, "UUID 형식이 아닙니다");
    return uuid == null ? null : CustomUuid.from(uuid.toLowerCase(Locale.ROOT));
  }

  private static String parseText(String value, Pattern pattern, String field, String message) {
    require(value == null || pattern.matcher(value).matches(), field, message);
    return value;
  }

  private static <T> T parseTemporal(
      String value, Pattern pattern, Function<String, T> parser, String field) {
    if (value == null) {
      return null;
    }
    require(pattern.matcher(value).matches(), field, "형식이 올바르지 않습니다");
    try {
      return parser.apply(value);
    } catch (DateTimeException e) {
      // 원인 예외의 메시지에 입력값이 들어 있어 이어 붙이지 않는다
      throw invalid(field, "없는 날짜나 시각입니다");
    }
  }

  private static <T> T lookUp(Map<String, T> values, String code, String field) {
    T found = code == null ? null : values.get(code);
    require(found != null, field, "쓸 수 없는 값입니다");
    return found;
  }

  private static void requireWhole(BigDecimal value, BigDecimal min, BigDecimal max, String field) {
    // 범위를 먼저 본다. 지수가 아주 큰 수를 정수로 펼치지 않는다
    require(
        value.compareTo(min) >= 0
            && value.compareTo(max) <= 0
            && value.stripTrailingZeros().scale() <= 0,
        field,
        min.toPlainString() + "~" + max.toPlainString() + " 의 정수여야 합니다");
  }

  private static void require(boolean condition, String field, String message) {
    if (!condition) {
      throw invalid(field, message);
    }
  }

  private static BusinessException invalid(String field, String message) {
    return new BusinessException(ErrorCode.INVALID_INPUT_VALUE, field + ": " + message)
        .addParameter("field", field);
  }
}
