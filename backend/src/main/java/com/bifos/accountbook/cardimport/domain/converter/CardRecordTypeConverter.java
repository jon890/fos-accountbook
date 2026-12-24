package com.bifos.accountbook.cardimport.domain.converter;

import com.bifos.accountbook.cardimport.domain.value.CardRecordType;
import com.bifos.accountbook.shared.converter.AbstractCodeEnumConverter;
import jakarta.persistence.Converter;

@Converter(autoApply = true)
public class CardRecordTypeConverter extends AbstractCodeEnumConverter<CardRecordType> {

  public CardRecordTypeConverter() {
    super(CardRecordType.class);
  }
}
