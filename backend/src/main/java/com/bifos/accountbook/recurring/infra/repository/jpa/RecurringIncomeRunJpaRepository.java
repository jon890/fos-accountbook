package com.bifos.accountbook.recurring.infra.repository.jpa;

import com.bifos.accountbook.recurring.domain.entity.RecurringIncomeRun;
import com.bifos.accountbook.shared.value.CustomUuid;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RecurringIncomeRunJpaRepository extends JpaRepository<RecurringIncomeRun, Long> {

  boolean existsByRecurringIncomeUuidAndYearMonth(CustomUuid recurringIncomeUuid, String yearMonth);
}
