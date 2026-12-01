package com.bifos.accountbook.expense.infra.repository.jpa;

import com.bifos.accountbook.expense.domain.entity.ExpenseRevision;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExpenseRevisionJpaRepository extends JpaRepository<ExpenseRevision, Long> {

  List<ExpenseRevision> findAllByExpenseUuidOrderByChangedAtAscIdAsc(CustomUuid expenseUuid);
}
