package com.bifos.accountbook.monthlygoal.application.dto;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 월 목표의 카테고리 한 줄. 지운 카테고리면 categoryName 이 null 이다. */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MonthlyGoalItemResponse {

  private String categoryUuid;

  private String categoryName;

  private BigDecimal amount;

  private String reason;
}
