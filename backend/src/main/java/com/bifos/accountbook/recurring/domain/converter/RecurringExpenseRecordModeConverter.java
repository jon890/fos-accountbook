package com.bifos.accountbook.recurring.domain.converter;

import com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode;
import com.bifos.accountbook.shared.converter.AbstractCodeEnumConverter;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class RecurringExpenseRecordModeConverter
    extends AbstractCodeEnumConverter<RecurringExpenseRecordMode> {

  public RecurringExpenseRecordModeConverter() {
    super(RecurringExpenseRecordMode.class);
  }
}
