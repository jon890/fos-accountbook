package com.bifos.accountbook.recurring.domain.repository;

import com.bifos.accountbook.recurring.domain.entity.RecurringExpense;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface RecurringExpenseRepository {

  record ActiveKey(CustomUuid familyUuid, CustomUuid uuid) {}

  record RecordedMonth(CustomUuid uuid, YearMonth month) {}

  RecurringExpense save(RecurringExpense recurringExpense);

  Optional<RecurringExpense> findActiveByUuid(CustomUuid uuid);

  /** 만든 순서다. */
  List<RecurringExpense> findAllActiveByFamilyUuid(String familyUuid);

  Optional<RecurringExpense> findActiveByFamilyUuidAndUuid(CustomUuid familyUuid, CustomUuid uuid);

  /** 실행 후보의 식별자만 읽는다. 설정 값은 가족을 잠근 뒤 다시 읽는다. */
  List<ActiveKey> findAllActiveKeys();

  /** 적용 시작일이 있는 설정의 실행 후보. 놓친 날을 보충하는 설정이다. */
  List<ActiveKey> findActiveKeysWithEffectiveFrom();

  boolean existsByRecurringExpenseUuidAndYearMonth(String recurringExpenseUuid, String yearMonth);

  /** 주어진 설정과 달 가운데 지출을 기록한 조합. 기록한 뒤 지운 지출도 센다. */
  Set<RecordedMonth> findRecordedMonths(Collection<CustomUuid> uuids, Collection<YearMonth> months);

  void moveRecurringExpenses(CustomUuid oldCategoryUuid, CustomUuid newCategoryUuid);
}
