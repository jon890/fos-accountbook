package com.bifos.accountbook.expense.infra.repository.impl;

import com.bifos.accountbook.expense.domain.entity.ExpenseRevision;
import com.bifos.accountbook.expense.domain.repository.ExpenseRevisionRepository;
import com.bifos.accountbook.expense.infra.repository.jpa.ExpenseRevisionJpaRepository;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class ExpenseRevisionRepositoryImpl implements ExpenseRevisionRepository {

  private final ExpenseRevisionJpaRepository jpaRepository;

  @Override
  public ExpenseRevision save(ExpenseRevision revision) {
    return jpaRepository.save(revision);
  }

  @Override
  public List<ExpenseRevision> saveAll(List<ExpenseRevision> revisions) {
    return jpaRepository.saveAll(revisions);
  }

  @Override
  public List<ExpenseRevision> findAllByExpenseUuid(CustomUuid expenseUuid) {
    return jpaRepository.findAllByExpenseUuidOrderByChangedAtAscIdAsc(expenseUuid);
  }
}
