package com.bifos.accountbook.cardimport.application.classification;

import com.bifos.accountbook.cardimport.domain.value.CardRecordType;

/**
 * 지출이나 할부 하나. 이 요청이 새로 만들 기록은 UUID 가 아직 없어 줄 번호로 가리킨다.
 *
 * @param uuid 이미 있는 기록의 UUID. 새로 만들 기록은 null
 * @param newRowIndex 새로 만들 기록의 줄 번호. 이미 있는 기록은 null
 */
public record RecordKey(CardRecordType type, String uuid, Integer newRowIndex) {

  public static RecordKey existing(CardRecordType type, String uuid) {
    return new RecordKey(type, uuid, null);
  }

  public static RecordKey createdBy(CardLine line) {
    CardRecordType type =
        line.isInstallment() ? CardRecordType.INSTALLMENT : CardRecordType.EXPENSE;
    return new RecordKey(type, null, line.rowIndex());
  }
}
