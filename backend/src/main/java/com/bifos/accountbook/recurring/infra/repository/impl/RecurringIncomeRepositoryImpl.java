package com.bifos.accountbook.recurring.infra.repository.impl;

import com.bifos.accountbook.recurring.domain.entity.RecurringIncome;
import com.bifos.accountbook.recurring.domain.repository.RecurringIncomeRepository;
import com.bifos.accountbook.recurring.domain.value.RecurringIncomeStatus;
import com.bifos.accountbook.recurring.infra.repository.jpa.RecurringIncomeJpaRepository;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class RecurringIncomeRepositoryImpl implements RecurringIncomeRepository {

  private final RecurringIncomeJpaRepository jpaRepository;

  @Override
  public RecurringIncome save(RecurringIncome recurringIncome) {
    return jpaRepository.save(recurringIncome);
  }

  @Override
  public Optional<RecurringIncome> findActiveByFamilyUuidAndUuid(
      CustomUuid familyUuid, CustomUuid uuid) {
    return jpaRepository.findByFamilyUuidAndUuidAndStatus(
        familyUuid, uuid, RecurringIncomeStatus.ACTIVE);
  }

  @Override
  public List<RecurringIncome> findAllActiveByFamilyUuid(CustomUuid familyUuid) {
    return jpaRepository.findAllByFamilyUuidAndStatusOrderByIdAsc(
        familyUuid, RecurringIncomeStatus.ACTIVE);
  }

  @Override
  public List<ActiveKey> findAllActiveKeys() {
    return jpaRepository.findAllByStatus(RecurringIncomeStatus.ACTIVE).stream()
        .map(income -> new ActiveKey(income.getFamilyUuid(), income.getUuid()))
        .toList();
  }

  @Override
  public void moveCategory(
      CustomUuid familyUuid, CustomUuid oldCategoryUuid, CustomUuid newCategoryUuid) {
    jpaRepository.moveCategory(familyUuid, oldCategoryUuid, newCategoryUuid);
  }
}
