package com.bifos.accountbook.monthlygoal.application.dto;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 카테고리 한 줄의 목표 대비 진행 (ADR-B30). 비율과 초과 여부는 서버가 계산하고 도구와 스킬은 그대로 쓴다.
 *
 * <p>percent 는 spent × 100 ÷ goal 을 올린 정수이고 goal 이 0 이면 null 이다. over80 은 spent × 100 > goal × 80
 * 이라 80% 와 같으면 거짓이다.
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MonthlyGoalProgressItem {

  private String categoryUuid;

  /** 지운 카테고리면 null. */
  private String categoryName;

  private BigDecimal goal;

  private BigDecimal spent;

  private BigDecimal remaining;

  private BigDecimal over;

  private Integer percent;

  private boolean over80;

  private boolean over100;
}
