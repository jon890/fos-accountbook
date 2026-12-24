package com.bifos.accountbook.cardimport.infra.repository.jpa;

import com.bifos.accountbook.cardimport.domain.entity.CardTransaction;
import com.bifos.accountbook.cardimport.domain.value.CardRecordType;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CardTransactionJpaRepository extends JpaRepository<CardTransaction, Long> {

  List<CardTransaction> findAllByFamilyUuidAndTransactionDateBetween(
      CustomUuid familyUuid, LocalDate from, LocalDate to);

  List<CardTransaction> findAllByFamilyUuidAndApprovalNumberIn(
      CustomUuid familyUuid, Collection<String> approvalNumbers);

  List<CardTransaction> findAllByFamilyUuidAndRecordTypeAndRecordUuidIn(
      CustomUuid familyUuid, CardRecordType recordType, Collection<CustomUuid> recordUuids);
}
