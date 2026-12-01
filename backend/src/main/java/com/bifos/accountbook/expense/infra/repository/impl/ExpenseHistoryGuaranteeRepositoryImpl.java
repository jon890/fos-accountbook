package com.bifos.accountbook.expense.infra.repository.impl;

import com.bifos.accountbook.expense.domain.entity.ExpenseHistoryGuarantee;
import com.bifos.accountbook.expense.domain.repository.ExpenseHistoryGuaranteeRepository;
import com.bifos.accountbook.expense.infra.repository.jpa.ExpenseHistoryGuaranteeJpaRepository;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class ExpenseHistoryGuaranteeRepositoryImpl implements ExpenseHistoryGuaranteeRepository {

  private final ExpenseHistoryGuaranteeJpaRepository jpaRepository;

  @Override
  public Optional<LocalDateTime> findStartedAt() {
    return jpaRepository
        .findById(ExpenseHistoryGuarantee.SINGLE_ID)
        .map(ExpenseHistoryGuarantee::getStartedAt);
  }

  @Override
  public void start(LocalDateTime startedAt) {
    jpaRepository.save(ExpenseHistoryGuarantee.startedAt(startedAt));
  }

  @Override
  public void stop() {
    jpaRepository.deleteById(ExpenseHistoryGuarantee.SINGLE_ID);
  }
}
