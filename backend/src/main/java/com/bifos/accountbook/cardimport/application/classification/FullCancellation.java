package com.bifos.accountbook.cardimport.application.classification;

import com.bifos.accountbook.cardimport.domain.value.CardFacts;

/** 승인번호가 같은 구매와 전액 취소의 짝. */
final class FullCancellation {

  static final int MAX_DAYS_AFTER_PURCHASE = 90;

  private FullCancellation() {}

  /** 한쪽이라도 승인번호가 없으면 같은 가게에서 다시 산 거래일 수 있어 짝으로 보지 않는다. */
  static boolean matches(CardFacts purchase, CardFacts cancellation) {
    return purchase.sameApproval(cancellation)
        && purchase.cardMatches(cancellation)
        && !cancellation.date().isBefore(purchase.date())
        && !cancellation.date().isAfter(purchase.date().plusDays(MAX_DAYS_AFTER_PURCHASE))
        && purchase.sameAmount(cancellation);
  }
}
