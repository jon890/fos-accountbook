package com.bifos.accountbook.dashboard.application.dto;

import java.math.BigDecimal;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 한 달의 일별 합계. 활성 지출의 실부담액과 수입을 모두 더하고 예산 제외 표시는 보지 않는다.
 *
 * <p>등록자별 월 누적과 등록자별 수입은 담지 않는다. 달력 홈은 누적 대신 예산 카드를 보이고, 등록자별로는 지출만 비교한다.
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DailyStatsResponse {

  private Integer year;
  private Integer month;

  /** 거래가 있는 날만 날짜 오름차순으로 담는다. */
  private List<DailyStat> dailyStats;

  private BigDecimal totalIncome;
  private BigDecimal totalExpense;
}
