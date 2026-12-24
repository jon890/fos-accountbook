package com.bifos.accountbook.cardimport.application.classification;

import com.bifos.accountbook.cardimport.domain.value.CardFacts;
import java.time.LocalDateTime;
import java.time.YearMonth;

/**
 * 취소의 원래 구매를 찾을 때 비교하는 카드 거래 구매.
 *
 * @param record 답을 기다리는 구매는 null
 * @param installmentStartMonth 지출이면 null
 * @param savedAt 저장된 때. 이 요청의 구매는 null
 */
record CardPurchase(
    CardFacts facts, RecordKey record, YearMonth installmentStartMonth, LocalDateTime savedAt) {}
