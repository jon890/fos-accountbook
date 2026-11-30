package com.bifos.accountbook.recurring.infra.repository.jpa;

import com.bifos.accountbook.recurring.domain.entity.RecurringIncome;
import com.bifos.accountbook.recurring.domain.value.RecurringIncomeStatus;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface RecurringIncomeJpaRepository extends JpaRepository<RecurringIncome, Long> {

  Optional<RecurringIncome> findByFamilyUuidAndUuidAndStatus(
      CustomUuid familyUuid, CustomUuid uuid, RecurringIncomeStatus status);

  List<RecurringIncome> findAllByFamilyUuidAndStatusOrderByIdAsc(
      CustomUuid familyUuid, RecurringIncomeStatus status);

  List<RecurringIncome> findAllByStatus(RecurringIncomeStatus status);

  @Modifying
  @Query(
      """
      UPDATE RecurringIncome income SET income.categoryUuid = :newCategoryUuid
      WHERE income.familyUuid = :familyUuid AND income.categoryUuid = :oldCategoryUuid
      """)
  void moveCategory(CustomUuid familyUuid, CustomUuid oldCategoryUuid, CustomUuid newCategoryUuid);
}
