package com.bifos.accountbook.expense.application.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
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
public class UpdateExpenseRequest {

  private String categoryUuid;

  @DecimalMin(value = "0.0", inclusive = false, message = "금액은 0보다 커야 합니다")
  @Digits(integer = 10, fraction = 2, message = "금액은 최대 10자리 정수와 2자리 소수를 가질 수 있습니다")
  private BigDecimal amount;

  @Size(max = 1000, message = "설명은 최대 1000자까지 가능합니다")
  private String description;

  private LocalDateTime date;

  /** 예산 계산에서 제외 여부 true인 경우 월별 예산 합계 계산에서 제외됩니다. */
  private Boolean excludeFromBudget;

  /** 돌려받은 금액의 합계. 보내지 않으면 저장된 값을 유지하고 0 이면 환급을 지운다 */
  @DecimalMin(value = "0.0", message = "환급액은 0 이상이어야 합니다")
  @Digits(integer = 10, fraction = 2, message = "환급액은 최대 10자리 정수와 2자리 소수를 가질 수 있습니다")
  private BigDecimal refundAmount;

  /** 환급받은 날짜. 한국 시간 오늘까지 적는다. 환급액만 바꿔 보내면 오늘이 된다 */
  private LocalDate refundedOn;

  /** 결제수단 UUID. 보내지 않으면 저장된 값을 유지한다. 지금 값과 같으면 삭제한 결제수단이어도 받는다 */
  private String paymentMethodUuid;

  /** true 면 결제수단을 비운다. paymentMethodUuid 와 함께 보낼 수 없다 */
  private Boolean clearPaymentMethod;
}
