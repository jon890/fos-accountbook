package com.bifos.accountbook.paymentmethod.application.dto;

import com.bifos.accountbook.paymentmethod.domain.entity.PaymentMethod;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentMethodResponse {

  private String uuid;
  private String name;

  public static PaymentMethodResponse from(PaymentMethod paymentMethod) {
    return PaymentMethodResponse.builder()
        .uuid(paymentMethod.getUuid().getValue())
        .name(paymentMethod.getName())
        .build();
  }
}
