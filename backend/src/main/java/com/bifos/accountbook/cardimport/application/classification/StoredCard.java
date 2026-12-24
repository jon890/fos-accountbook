package com.bifos.accountbook.cardimport.application.classification;

import com.bifos.accountbook.cardimport.domain.value.CardFacts;
import java.time.LocalDateTime;

/** 저장된 카드 거래. */
public record StoredCard(
    String number,
    CardFacts facts,
    RecordKey record,
    boolean createdRecord,
    boolean otherReading,
    LocalDateTime createdAt) {}
