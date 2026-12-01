package com.bifos.accountbook.expense.infra.repository.jpa;

import com.bifos.accountbook.expense.domain.entity.ExpenseHistoryGuarantee;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExpenseHistoryGuaranteeJpaRepository
    extends JpaRepository<ExpenseHistoryGuarantee, Short> {}
