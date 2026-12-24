package com.bifos.accountbook.paymentmethod.domain.converter;

import com.bifos.accountbook.paymentmethod.domain.value.PaymentMethodStatus;
import com.bifos.accountbook.shared.converter.AbstractCodeEnumConverter;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class PaymentMethodStatusConverter extends AbstractCodeEnumConverter<PaymentMethodStatus> {

  public PaymentMethodStatusConverter() {
    super(PaymentMethodStatus.class);
  }
}
