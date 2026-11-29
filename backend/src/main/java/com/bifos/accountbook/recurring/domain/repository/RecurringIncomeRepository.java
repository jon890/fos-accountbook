package com.bifos.accountbook.recurring.domain.repository;

import com.bifos.accountbook.recurring.domain.entity.RecurringIncome;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.util.List;
import java.util.Optional;

public interface RecurringIncomeRepository {

  RecurringIncome save(RecurringIncome recurringIncome);

  Optional<RecurringIncome> findActiveByFamilyUuidAndUuid(CustomUuid familyUuid, CustomUuid uuid);

  List<RecurringIncome> findAllActiveByFamilyUuid(CustomUuid familyUuid);

  /** 자동 기록 후보. 판정은 생성 트랜잭션이 가족 잠금 뒤 최신 값으로 한다. */
  List<ActiveKey> findAllActiveKeys();

  record ActiveKey(CustomUuid familyUuid, CustomUuid uuid) {}

  void moveCategory(CustomUuid familyUuid, CustomUuid oldCategoryUuid, CustomUuid newCategoryUuid);
}
