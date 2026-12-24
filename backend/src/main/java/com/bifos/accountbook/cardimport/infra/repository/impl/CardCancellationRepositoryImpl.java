package com.bifos.accountbook.cardimport.infra.repository.impl;

import com.bifos.accountbook.cardimport.domain.entity.CardCancellation;
import com.bifos.accountbook.cardimport.domain.repository.CardCancellationRepository;
import com.bifos.accountbook.cardimport.domain.value.CardRecordType;
import com.bifos.accountbook.cardimport.infra.repository.jpa.CardCancellationJpaRepository;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class CardCancellationRepositoryImpl implements CardCancellationRepository {

  private final CardCancellationJpaRepository jpaRepository;

  @Override
  public CardCancellation saveAndFlush(CardCancellation cardCancellation) {
    return jpaRepository.saveAndFlush(cardCancellation);
  }

  @Override
  public Optional<CardCancellation> findById(Long id) {
    return jpaRepository.findById(id);
  }

  @Override
  public List<CardCancellation> findAllByFamilyUuidAndDateBetween(
      CustomUuid familyUuid, LocalDate from, LocalDate to) {
    return jpaRepository.findAllByFamilyUuidAndCancellationDateBetween(familyUuid, from, to);
  }

  @Override
  public List<CardCancellation> findAllByFamilyUuidAndRecordIn(
      CustomUuid familyUuid, CardRecordType recordType, Collection<CustomUuid> recordUuids) {
    return recordUuids.isEmpty()
        ? List.of()
        : jpaRepository.findAllByFamilyUuidAndRecordTypeAndRecordUuidIn(
            familyUuid, recordType, recordUuids);
  }
}
