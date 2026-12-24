package com.bifos.accountbook.cardimport.application.classification;

import com.bifos.accountbook.cardimport.domain.value.ForeignAmount;

/** 새로 만드는 지출의 메모와 할부의 이름. */
public final class RecordText {

  private static final int MAX_INSTALLMENT_NAME = 50;

  private RecordText() {}

  /** 할부는 가맹점의 앞 50자, 지출은 가맹점이고 해외 결제면 뒤에 현지 금액을 붙인다. */
  public static String of(CardLine line) {
    String merchant = line.facts().merchant();
    if (line.isInstallment()) {
      return truncated(merchant);
    }
    ForeignAmount foreign = line.facts().foreignAmount();
    return foreign == null
        ? merchant
        : merchant + " (" + foreign.currency() + " " + foreign.plainAmount() + ")";
  }

  private static String truncated(String merchant) {
    if (merchant.length() <= MAX_INSTALLMENT_NAME) {
      return merchant;
    }
    // 두 칸을 쓰는 글자의 가운데를 자르지 않는다
    int end =
        Character.isHighSurrogate(merchant.charAt(MAX_INSTALLMENT_NAME - 1))
            ? MAX_INSTALLMENT_NAME - 1
            : MAX_INSTALLMENT_NAME;
    return merchant.substring(0, end).strip();
  }
}
