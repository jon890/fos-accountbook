package com.bifos.accountbook.cardimport.domain.value;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** 거래를 가져올 수 있는 카드사. 이름을 다르게 적으면 거래 번호가 달라져 중복을 막지 못하므로 정한 값만 받는다. */
public enum CardCompany {
  LOTTE,
  SHINHAN,
  SAMSUNG,
  HYUNDAI,
  KB,
  HANA,
  WOORI,
  BC,
  NH,
  IBK,
  KAKAOBANK,
  TOSSBANK,
  KBANK;

  /** 요청, 거래 번호, DB 에 쓰는 소문자 값. */
  public String code() {
    return name().toLowerCase(Locale.ROOT);
  }

  public static Optional<CardCompany> fromCode(String code) {
    return Arrays.stream(values()).filter(company -> company.code().equals(code)).findFirst();
  }
}
