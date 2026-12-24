package com.bifos.accountbook.cardimport.domain.repository;

import com.bifos.accountbook.cardimport.domain.entity.CardTransaction;
import com.bifos.accountbook.cardimport.domain.value.CardRecordType;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface CardTransactionRepository {

  CardTransaction save(CardTransaction cardTransaction);

  /** 승인일이 기간 안(양 끝 포함)인 거래. */
  List<CardTransaction> findAllByFamilyUuidAndDateBetween(
      CustomUuid familyUuid, LocalDate from, LocalDate to);

  List<CardTransaction> findAllByFamilyUuidAndApprovalNumberIn(
      CustomUuid familyUuid, Collection<String> approvalNumbers);

  List<CardTransaction> findAllByFamilyUuidAndRecordIn(
      CustomUuid familyUuid, CardRecordType recordType, Collection<CustomUuid> recordUuids);
}
