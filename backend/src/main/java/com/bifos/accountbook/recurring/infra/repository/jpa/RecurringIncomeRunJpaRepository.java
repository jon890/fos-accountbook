package com.bifos.accountbook.recurring.infra.repository.jpa;

import com.bifos.accountbook.recurring.domain.entity.RecurringIncomeRun;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RecurringIncomeRunJpaRepository extends JpaRepository<RecurringIncomeRun, Long> {

  boolean existsByRecurringIncomeUuidAndYearMonth(CustomUuid recurringIncomeUuid, String yearMonth);

  long countByFamilyUuidAndProcessedDate(CustomUuid familyUuid, LocalDate processedDate);

  List<RecurringIncomeRun> findAllByRecurringIncomeUuidInAndYearMonth(
      Collection<CustomUuid> uuids, String yearMonth);
}
