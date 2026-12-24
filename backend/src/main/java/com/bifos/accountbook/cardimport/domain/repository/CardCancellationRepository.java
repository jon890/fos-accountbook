package com.bifos.accountbook.cardimport.domain.repository;

import com.bifos.accountbook.cardimport.domain.entity.CardCancellation;
import com.bifos.accountbook.cardimport.domain.value.CardRecordType;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CardCancellationRepository {

  /** 저장하고 바로 DB 에 보낸다. 거래 번호가 겹치면 여기서 실패한다. */
  CardCancellation saveAndFlush(CardCancellation cardCancellation);

  Optional<CardCancellation> findById(Long id);

  /** 취소일이 기간 안(양 끝 포함)인 취소. */
  List<CardCancellation> findAllByFamilyUuidAndDateBetween(
      CustomUuid familyUuid, LocalDate from, LocalDate to);

  List<CardCancellation> findAllByFamilyUuidAndRecordIn(
      CustomUuid familyUuid, CardRecordType recordType, Collection<CustomUuid> recordUuids);
}
