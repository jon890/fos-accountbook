package com.bifos.accountbook.cardimport.application.service;

import com.bifos.accountbook.cardimport.application.classification.CardLine;
import com.bifos.accountbook.cardimport.application.classification.Resolution;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.util.List;
import java.util.Map;

/**
 * 규칙을 확인한 요청.
 *
 * @param lines 거래 번호를 붙인 줄. rowIndex 순
 * @param choices 줄 번호별로 고른 카테고리와 결제수단
 * @param resolutions 거래 번호별 사용자의 답
 */
record ParsedCardTransactions(
    List<CardLine> lines, Map<Integer, Choice> choices, Map<String, Resolution> resolutions) {

  /** 고르지 않은 값은 null 이다. */
  record Choice(CustomUuid categoryUuid, String paymentMethodName) {}
}
