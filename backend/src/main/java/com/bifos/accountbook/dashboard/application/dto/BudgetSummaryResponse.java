package com.bifos.accountbook.dashboard.application.dto;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 달력 홈이 한 번에 받는 예산, 생활비와 예산 항목별 쓴 금액과 한도. */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BudgetSummaryResponse {

  private Integer year;

  private Integer month;

  /** 예산 합계(항목 지출 포함)와 월 예산. 한도 0 은 월 예산을 정하지 않은 것이다. */
  private BudgetSummaryAmount total;

  /** 생활비(항목 지출 제외)와 계산된 한도. 한도는 월 예산에서 항목 한도 합을 뺀 값이고 0 보다 작으면 0 이다. */
  private BudgetSummaryAmount living;

  /** 항목 한도 합이 월 예산을 넘었는지. 월 예산이 0 이면 항상 false 다. */
  private Boolean allocationExceeded;

  /** 활성 예산 항목. 만든 순서다. 항목이 없으면 빈 목록이고, 한도 0 은 한도 없음이다. */
  private List<BudgetSummaryItem> items;
}
