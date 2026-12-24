package com.bifos.accountbook.cardimport.application.classification;

/** 화면에서 읽은 줄의 종류. */
public enum LineKind {
  PURCHASE,
  CANCELLATION,
  /** 카드 대금 출금. */
  CARD_BILL
}
