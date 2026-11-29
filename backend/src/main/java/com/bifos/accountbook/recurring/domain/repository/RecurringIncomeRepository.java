package com.bifos.accountbook.recurring.domain.repository;

import com.bifos.accountbook.recurring.domain.entity.RecurringIncome;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.util.Optional;

public interface RecurringIncomeRepository {

  RecurringIncome save(RecurringIncome recurringIncome);

  Optional<RecurringIncome> findActiveByFamilyUuidAndUuid(CustomUuid familyUuid, CustomUuid uuid);

  void moveCategory(CustomUuid familyUuid, CustomUuid oldCategoryUuid, CustomUuid newCategoryUuid);
}
