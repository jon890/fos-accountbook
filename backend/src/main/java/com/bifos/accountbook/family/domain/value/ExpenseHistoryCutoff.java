package com.bifos.accountbook.family.domain.value;

import java.time.LocalDateTime;

/** 가족의 지출 이력 시각 상한 (ADR-B31). 조회와 쓰기가 확정한 가장 늦은 시각이며, 한 번도 확정하지 않았으면 {@code value} 가 null 이다. */
public record ExpenseHistoryCutoff(LocalDateTime value) {}
