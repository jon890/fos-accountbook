package com.bifos.accountbook.expense.application.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateExpenseRequest {

  @NotNull(message = "카테고리는 필수입니다")
  private String categoryUuid;

  @NotNull(message = "금액은 필수입니다")
  @DecimalMin(value = "0.0", inclusive = false, message = "금액은 0보다 커야 합니다")
  @Digits(integer = 10, fraction = 2, message = "금액은 최대 10자리 정수와 2자리 소수를 가질 수 있습니다")
  private BigDecimal amount;

  @Size(max = 1000, message = "설명은 최대 1000자까지 가능합니다")
  private String description;

  private LocalDateTime date;

  /** 예산 계산에서 제외 여부 true인 경우 월별 예산 합계 계산에서 제외됩니다. */
  private Boolean excludeFromBudget;

  /** 돌려받은 금액의 합계. 보내지 않으면 환급이 없다 */
  @DecimalMin(value = "0.0", message = "환급액은 0 이상이어야 합니다")
  @Digits(integer = 10, fraction = 2, message = "환급액은 최대 10자리 정수와 2자리 소수를 가질 수 있습니다")
  private BigDecimal refundAmount;

  /** 환급받은 날짜. 한국 시간 오늘까지 적는다. 환급액만 보내면 오늘이 된다 */
  private LocalDate refundedOn;

  /** 결제수단 UUID. 가족의 활성 결제수단만 받는다. 보내지 않으면 없음이다 */
  private String paymentMethodUuid;
}
