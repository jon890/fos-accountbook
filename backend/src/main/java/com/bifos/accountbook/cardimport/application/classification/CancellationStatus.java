package com.bifos.accountbook.cardimport.application.classification;

import java.util.Locale;

/** 취소에 대해 비서가 할 일. */
public enum CancellationStatus {
  ALREADY_HANDLED,
  PURCHASE_PENDING,
  NOT_RECORDED,
  CONFIRM_ORIGINAL,
  CONFIRM_DELETE,
  CONFIRM_REFUND;

  public String apiValue() {
    return name().toLowerCase(Locale.ROOT);
  }
}
