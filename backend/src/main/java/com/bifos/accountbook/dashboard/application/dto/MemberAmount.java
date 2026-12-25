package com.bifos.accountbook.dashboard.application.dto;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 등록자 한 사람의 합계. */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MemberAmount {

  private String userUuid;
  private BigDecimal amount;
}
