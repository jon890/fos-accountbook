package com.bifos.accountbook.cardimport.infra.repository.jpa;

import com.bifos.accountbook.cardimport.domain.entity.CardCancellation;
import com.bifos.accountbook.cardimport.domain.value.CardRecordType;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CardCancellationJpaRepository extends JpaRepository<CardCancellation, Long> {

  List<CardCancellation> findAllByFamilyUuidAndCancellationDateBetween(
      CustomUuid familyUuid, LocalDate from, LocalDate to);

  List<CardCancellation> findAllByFamilyUuidAndRecordTypeAndRecordUuidIn(
      CustomUuid familyUuid, CardRecordType recordType, Collection<CustomUuid> recordUuids);
}
