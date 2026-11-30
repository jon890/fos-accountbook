package com.bifos.accountbook.recurring.presentation.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 보낸 필드만 바꾼다. 일정을 생략하거나 같은 일정을 보내면 적용 시작일을 유지한다. */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class UpdateRecurringIncomeRequest {

  @Size(min = 1, max = 100, message = "이름은 1~100자여야 합니다")
  private String name;

  @DecimalMin(value = "0.0", inclusive = false, message = "금액은 0보다 커야 합니다")
  @Digits(integer = 10, fraction = 2, message = "금액은 최대 10자리 정수와 2자리 소수를 가질 수 있습니다")
  private BigDecimal amount;

  private String categoryUuid;

  @Valid private RecurringIncomeScheduleRequest schedule;
}
