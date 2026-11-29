package com.bifos.accountbook.recurring.domain.converter;

import com.bifos.accountbook.recurring.domain.value.RecurringIncomeStatus;
import com.bifos.accountbook.shared.converter.AbstractCodeEnumConverter;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class RecurringIncomeStatusConverter
    extends AbstractCodeEnumConverter<RecurringIncomeStatus> {

  public RecurringIncomeStatusConverter() {
    super(RecurringIncomeStatus.class);
  }
}
