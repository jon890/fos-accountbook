package com.bifos.accountbook.paymentmethod.application.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 결제수단 추가와 이름 변경이 함께 쓰는 요청. */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class PaymentMethodRequest {

  // 길이는 공백을 정리한 뒤 기준이라 PaymentMethodName 이 검사한다
  @NotBlank(message = "결제수단 이름은 필수입니다")
  private String name;
}
