package com.bifos.accountbook.cardimport.application.classification;

import com.bifos.accountbook.cardimport.domain.value.CardFacts;
import java.time.LocalDateTime;

/**
 * 처리를 마친 취소.
 *
 * @param record 원래 구매의 기록. 모르거나 없으면 null
 */
public record ClosedCancellation(
    Long id, String number, CardFacts facts, RecordKey record, LocalDateTime closedAt) {}
