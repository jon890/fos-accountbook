package com.bifos.accountbook.expense.domain.repository;

import com.bifos.accountbook.expense.domain.entity.ExpenseRevision;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.util.List;

/** 지출의 고치기 전 값 저장소 (ADR-B31). 줄은 쌓기만 하고 지우지 않는다. */
public interface ExpenseRevisionRepository {

  ExpenseRevision save(ExpenseRevision revision);

  List<ExpenseRevision> saveAll(List<ExpenseRevision> revisions);

  /** 한 지출의 줄을 바꾼 시각, id 순으로 읽는다. */
  List<ExpenseRevision> findAllByExpenseUuid(CustomUuid expenseUuid);
}
