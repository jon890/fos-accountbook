package com.bifos.accountbook.cardimport.application.classification;

import java.util.Locale;

/** 사용자에게 같은 구매인지 묻는 이유. */
public enum AskReason {
  RESOLUTION_FAILED,
  CARD_DIFFERS,
  MERCHANT_DIFFERS,
  AMOUNT_DIFFERS,
  REPEATED_ROW,
  SEVERAL_RECORDS,
  SEVERAL_TRANSACTIONS,
  RECURRING_SCHEDULED,
  INSTALLMENT_AS_EXPENSE;

  public String apiValue() {
    return name().toLowerCase(Locale.ROOT);
  }
}
