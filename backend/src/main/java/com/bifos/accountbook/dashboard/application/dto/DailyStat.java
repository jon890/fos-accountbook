package com.bifos.accountbook.dashboard.application.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 거래가 있는 하루의 가족 합계와 등록자별 지출. */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DailyStat {

  private LocalDate date;

  @Builder.Default private BigDecimal income = BigDecimal.ZERO;

  @Builder.Default private BigDecimal expense = BigDecimal.ZERO;

  /** 그날 지출이 있는 등록자만 담는다. userUuid 오름차순이다. */
  @Builder.Default private List<MemberAmount> memberExpenses = new ArrayList<>();
}
