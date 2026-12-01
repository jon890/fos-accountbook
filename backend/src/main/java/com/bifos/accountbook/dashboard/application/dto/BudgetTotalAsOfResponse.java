package com.bifos.accountbook.dashboard.application.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 시각 당시 예산 대상 지출 합계 응답 (ADR-B31). {@code tracked} 가 거짓이면 그 시각의 상태를 되짚을 수 없어 {@code total} 이 null
 * 이다.
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BudgetTotalAsOfResponse {

  /** 대상 달 (YYYY-MM). */
  private String month;

  /** 기준 시각. 시간대 오프셋이 붙는다. */
  private OffsetDateTime at;

  private BigDecimal total;

  private boolean tracked;
}
