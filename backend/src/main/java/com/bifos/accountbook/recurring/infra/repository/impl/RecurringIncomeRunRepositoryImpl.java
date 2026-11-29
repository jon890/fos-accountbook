package com.bifos.accountbook.recurring.infra.repository.impl;

import com.bifos.accountbook.recurring.domain.entity.RecurringIncomeRun;
import com.bifos.accountbook.recurring.domain.repository.RecurringIncomeRunRepository;
import com.bifos.accountbook.recurring.infra.repository.jpa.RecurringIncomeRunJpaRepository;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class RecurringIncomeRunRepositoryImpl implements RecurringIncomeRunRepository {

  private final RecurringIncomeRunJpaRepository jpaRepository;

  @Override
  public RecurringIncomeRun save(RecurringIncomeRun run) {
    return jpaRepository.save(run);
  }

  @Override
  public boolean existsByRecurringIncomeUuidAndYearMonth(
      CustomUuid recurringIncomeUuid, YearMonth yearMonth) {
    return jpaRepository.existsByRecurringIncomeUuidAndYearMonth(
        recurringIncomeUuid, yearMonth.toString());
  }

  @Override
  public long countByFamilyUuidAndProcessedDate(CustomUuid familyUuid, LocalDate processedDate) {
    return jpaRepository.countByFamilyUuidAndProcessedDate(familyUuid, processedDate);
  }

  @Override
  public Set<CustomUuid> findProcessedUuids(
      Collection<CustomUuid> recurringIncomeUuids, YearMonth yearMonth) {
    if (recurringIncomeUuids.isEmpty()) {
      return Set.of();
    }
    return jpaRepository
        .findAllByRecurringIncomeUuidInAndYearMonth(recurringIncomeUuids, yearMonth.toString())
        .stream()
        .map(RecurringIncomeRun::getRecurringIncomeUuid)
        .collect(Collectors.toSet());
  }
}
