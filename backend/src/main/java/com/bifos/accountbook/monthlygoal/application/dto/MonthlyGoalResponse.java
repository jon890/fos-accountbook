package com.bifos.accountbook.monthlygoal.application.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 한 달 목표 (ADR-B30). 저장한 적이 없는 달은 버전 0, 빈 항목이고 확정 칸이 null 이다. confirmedAt 은 시간대 오프셋이 붙는다. */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.ALWAYS)
public class MonthlyGoalResponse {

  /** 달 (YYYY-MM). */
  private String month;

  private int version;

  private OffsetDateTime confirmedAt;

  private String confirmedByName;

  /** 요청한 사용자가 확정한 사람인지. */
  private boolean confirmedByMe;

  private List<MonthlyGoalItemResponse> items;
}
