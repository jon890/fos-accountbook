package com.bifos.accountbook.cardimport.application.classification;

import com.bifos.accountbook.cardimport.domain.value.CardFacts;
import com.bifos.accountbook.cardimport.domain.value.MerchantName;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 거래 번호를 만든다. 형식을 바꾸면 이미 저장한 거래와 맞지 않아 중복을 막지 못한다 (ADR-B32). */
public final class TransactionNumbers {

  private static final String UNKNOWN = "-";
  private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmm");

  private TransactionNumbers() {}

  /** 줄마다 거래 번호를 붙여 rowIndex 순으로 돌려준다. 순번은 같은 종류에서 나머지 값이 모두 같은 줄을 rowIndex 순으로 센 값이다. */
  public static List<CardLine> assign(List<CardLine> lines) {
    Map<String, Integer> counts = new HashMap<>();
    return lines.stream()
        .sorted(Comparator.comparingInt(CardLine::rowIndex))
        .map(line -> assign(line, counts))
        .toList();
  }

  private static CardLine assign(CardLine line, Map<String, Integer> counts) {
    CardFacts facts = line.facts();
    if (line.kind() == LineKind.CARD_BILL) {
      return line;
    }
    if (line.kind() == LineKind.PURCHASE && facts.approvalNumber() != null) {
      String number =
          String.join(
              ":",
              "A",
              facts.cardCompany(),
              facts.approvalNumber(),
              facts.date().toString(),
              orUnknown(facts.cardRef()));
      return line.numbered(number, 1);
    }
    String prefix =
        line.kind() == LineKind.PURCHASE
            ? String.join(":", "N", facts.cardCompany(), described(facts))
            : String.join(
                ":", "C", facts.cardCompany(), orUnknown(facts.approvalNumber()), described(facts));
    int ordinal = counts.merge(prefix, 1, Integer::sum);
    return line.numbered(prefix + ":" + ordinal, ordinal);
  }

  /** 날짜부터 가맹점까지. */
  private static String described(CardFacts facts) {
    return String.join(
        ":",
        facts.date().toString(),
        timeText(facts.time()),
        amountText(facts),
        orUnknown(facts.cardRef()),
        MerchantName.hash(facts.merchant()));
  }

  private static String timeText(LocalTime time) {
    return time != null ? time.format(TIME) : UNKNOWN;
  }

  /** 금액을 모르는 줄은 저장하지 않으므로 번호의 금액 자리만 채운다. */
  private static String amountText(CardFacts facts) {
    if (facts.foreignAmount() != null) {
      return facts.foreignAmount().currency() + facts.foreignAmount().plainAmount();
    }
    return facts.amount() != null ? "KRW" + facts.amount().toBigIntegerExact() : UNKNOWN;
  }

  private static String orUnknown(String value) {
    return value != null ? value : UNKNOWN;
  }
}
