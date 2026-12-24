package com.bifos.accountbook.cardimport.application.classification;

import java.util.Locale;

/** 저장하지 않고 제외한 이유. */
public enum SkipReason {
  CARD_BILL,
  UNCERTAIN_READING,
  KRW_AMOUNT_MISSING,
  DUPLICATE_ROW;

  public String apiValue() {
    return name().toLowerCase(Locale.ROOT);
  }
}
