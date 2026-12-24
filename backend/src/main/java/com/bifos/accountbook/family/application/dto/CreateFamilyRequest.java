package com.bifos.accountbook.family.application.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateFamilyRequest {

  @NotBlank(message = "가족 이름은 필수입니다")
  @Size(min = 1, max = 100, message = "가족 이름은 1-100자 사이여야 합니다")
  private String name;

  @DecimalMin(value = "0.0", message = "월 예산은 0 이상이어야 합니다")
  // DECIMAL(15, 2) 이 셋째 자리에서 반올림해 저장하므로, 반올림하면 14자리가 되는 값부터 거절한다
  @DecimalMax(value = "9999999999999.995", inclusive = false, message = "월 예산은 정수 13자리를 넘을 수 없습니다")
  private BigDecimal monthlyBudget;
}
