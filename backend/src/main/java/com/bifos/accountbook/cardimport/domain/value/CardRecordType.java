package com.bifos.accountbook.cardimport.domain.value;

import com.bifos.accountbook.shared.value.CodeEnum;
import java.util.Locale;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 카드 거래가 가리키는 가계부 기록의 종류. */
@Getter
@RequiredArgsConstructor
public enum CardRecordType implements CodeEnum {
  EXPENSE("EXPENSE"),

  INSTALLMENT("INSTALLMENT");

  private final String code;

  /** API 의 소문자 값. */
  public String apiValue() {
    return code.toLowerCase(Locale.ROOT);
  }
}
