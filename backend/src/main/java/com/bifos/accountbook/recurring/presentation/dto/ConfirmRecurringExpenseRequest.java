package com.bifos.accountbook.recurring.presentation.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor
@AllArgsConstructor
public class ConfirmRecurringExpenseRequest {

  /** 예정한 달(YYYY-MM). 실제로 낸 날짜의 달과 다를 수 있다. */
  @NotBlank(message = "예정한 달은 필수입니다")
  private String yearMonth;

  @NotNull(message = "금액은 필수입니다")
  @DecimalMin(value = "0.0", inclusive = false, message = "금액은 0보다 커야 합니다")
  @Digits(integer = 10, fraction = 2, message = "금액은 최대 10자리 정수와 2자리 소수를 가질 수 있습니다")
  private BigDecimal amount;

  /** 실제로 낸 날짜. 생략하면 예정일이다. */
  private LocalDate date;
}
