package com.bifos.accountbook.recurring.domain.repository;

import com.bifos.accountbook.recurring.domain.entity.RecurringIncomeRun;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.Set;

public interface RecurringIncomeRunRepository {

  RecurringIncomeRun save(RecurringIncomeRun run);

  boolean existsByRecurringIncomeUuidAndYearMonth(
      CustomUuid recurringIncomeUuid, YearMonth yearMonth);

  long countByFamilyUuidAndProcessedDate(CustomUuid familyUuid, LocalDate processedDate);

  /** 주어진 설정 가운데 그 달 처리 이력이 있는 설정 UUID. 빈 목록이면 쿼리 없이 빈 집합이다. */
  Set<CustomUuid> findProcessedUuids(
      Collection<CustomUuid> recurringIncomeUuids, YearMonth yearMonth);
}
