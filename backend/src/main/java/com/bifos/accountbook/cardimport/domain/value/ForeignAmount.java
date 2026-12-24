package com.bifos.accountbook.cardimport.domain.value;

import java.math.BigDecimal;

/** 해외 결제의 통화와 현지 금액. 끝의 0 을 빼 두어 12.3 과 12.30 이 같은 값이 된다. */
public record ForeignAmount(String currency, BigDecimal amount) {

  public ForeignAmount {
    amount = amount.stripTrailingZeros();
  }

  /** 끝의 0 과 지수 표기가 없는 금액. */
  public String plainAmount() {
    return amount.toPlainString();
  }
}
