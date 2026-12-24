package com.bifos.accountbook.cardimport.application.classification;

import java.util.Locale;

/** 이미 있는 기록을 알아본 방법. */
public enum MatchedBy {
  TRANSACTION_NUMBER,
  LINKED,
  OTHER_READING;

  public String apiValue() {
    return name().toLowerCase(Locale.ROOT);
  }
}
