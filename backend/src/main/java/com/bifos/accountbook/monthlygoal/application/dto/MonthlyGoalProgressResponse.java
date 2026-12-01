package com.bifos.accountbook.monthlygoal.application.dto;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 한 달 목표 대비 진행. 목표가 없는 달은 버전 0 과 빈 항목이다. */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MonthlyGoalProgressResponse {

  /** 달 (YYYY-MM). */
  private String month;

  private int version;

  private List<MonthlyGoalProgressItem> items;
}
