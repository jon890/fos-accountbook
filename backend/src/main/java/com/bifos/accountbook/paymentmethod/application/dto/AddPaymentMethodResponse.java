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
public class AddPaymentMethodResponse {

  private String uuid;
  private String name;

  /** 새로 만들었으면 true. 있던 것을 주거나 지운 것을 되살렸으면 false 다 */
  private boolean created;

  public static AddPaymentMethodResponse from(PaymentMethod paymentMethod, boolean created) {
    return AddPaymentMethodResponse.builder()
        .uuid(paymentMethod.getUuid().getValue())
        .name(paymentMethod.getName())
        .created(created)
        .build();
  }
}
