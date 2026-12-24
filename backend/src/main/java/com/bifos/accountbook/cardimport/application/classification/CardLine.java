package com.bifos.accountbook.cardimport.application.classification;

import com.bifos.accountbook.cardimport.domain.value.CardFacts;
import java.time.YearMonth;

/**
 * 요청의 한 줄.
 *
 * @param installmentMonths 일시불은 null
 * @param firstPaymentMonth 할부의 첫 결제 월. 화면에 없으면 null
 * @param number 거래 번호. 카드 대금 줄은 null
 * @param ordinal 거래 번호의 순번. 순번이 없는 번호는 1
 */
public record CardLine(
    int rowIndex,
    LineKind kind,
    CardFacts facts,
    Integer installmentMonths,
    YearMonth firstPaymentMonth,
    boolean uncertain,
    String number,
    int ordinal) {

  private static final long DEFAULT_PAYMENT_DELAY_MONTHS = 1;

  public boolean isInstallment() {
    return installmentMonths != null;
  }

  /** 할부의 첫 결제 월. 화면에 없으면 승인한 달의 다음 달이다. */
  public YearMonth startMonth() {
    return firstPaymentMonth != null
        ? firstPaymentMonth
        : YearMonth.from(facts.date()).plusMonths(DEFAULT_PAYMENT_DELAY_MONTHS);
  }

  CardLine numbered(String newNumber, int newOrdinal) {
    return new CardLine(
        rowIndex,
        kind,
        facts,
        installmentMonths,
        firstPaymentMonth,
        uncertain,
        newNumber,
        newOrdinal);
  }
}
