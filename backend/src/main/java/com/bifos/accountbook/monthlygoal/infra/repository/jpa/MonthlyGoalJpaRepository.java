package com.bifos.accountbook.monthlygoal.infra.repository.jpa;

import com.bifos.accountbook.monthlygoal.domain.entity.MonthlyGoal;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MonthlyGoalJpaRepository extends JpaRepository<MonthlyGoal, Long> {

  Optional<MonthlyGoal> findByFamilyUuidAndYearMonth(CustomUuid familyUuid, String yearMonth);
}
