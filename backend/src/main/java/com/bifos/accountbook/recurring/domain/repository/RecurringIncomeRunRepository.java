package com.bifos.accountbook.recurring.domain.repository;

import com.bifos.accountbook.recurring.domain.entity.RecurringIncomeRun;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.YearMonth;

public interface RecurringIncomeRunRepository {

  RecurringIncomeRun save(RecurringIncomeRun run);

  boolean existsByRecurringIncomeUuidAndYearMonth(
      CustomUuid recurringIncomeUuid, YearMonth yearMonth);
}
