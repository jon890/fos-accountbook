package com.bifos.accountbook.cardimport.infra.repository.impl;

import com.bifos.accountbook.cardimport.domain.entity.CardTransaction;
import com.bifos.accountbook.cardimport.domain.repository.CardTransactionRepository;
import com.bifos.accountbook.cardimport.domain.value.CardRecordType;
import com.bifos.accountbook.cardimport.infra.repository.jpa.CardTransactionJpaRepository;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class CardTransactionRepositoryImpl implements CardTransactionRepository {

  private final CardTransactionJpaRepository jpaRepository;

  @Override
  public CardTransaction save(CardTransaction cardTransaction) {
    return jpaRepository.save(cardTransaction);
  }

  @Override
  public List<CardTransaction> findAllByFamilyUuidAndApprovalNumberIn(
      CustomUuid familyUuid, Collection<String> approvalNumbers) {
    return approvalNumbers.isEmpty()
        ? List.of()
        : jpaRepository.findAllByFamilyUuidAndApprovalNumberIn(familyUuid, approvalNumbers);
  }

  @Override
  public List<CardTransaction> findAllByFamilyUuidAndDateBetween(
      CustomUuid familyUuid, LocalDate from, LocalDate to) {
    return jpaRepository.findAllByFamilyUuidAndTransactionDateBetween(familyUuid, from, to);
  }

  @Override
  public List<CardTransaction> findAllByFamilyUuidAndRecordIn(
      CustomUuid familyUuid, CardRecordType recordType, Collection<CustomUuid> recordUuids) {
    return recordUuids.isEmpty()
        ? List.of()
        : jpaRepository.findAllByFamilyUuidAndRecordTypeAndRecordUuidIn(
            familyUuid, recordType, recordUuids);
  }
}
