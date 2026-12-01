package com.bifos.accountbook.monthlygoal.infra.repository.jpa;

import com.bifos.accountbook.monthlygoal.domain.entity.MonthlyGoalItem;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MonthlyGoalItemJpaRepository extends JpaRepository<MonthlyGoalItem, Long> {

  List<MonthlyGoalItem> findAllByMonthlyGoalUuidOrderByIdAsc(CustomUuid monthlyGoalUuid);

  @Modifying(flushAutomatically = true)
  @Query("DELETE FROM MonthlyGoalItem i WHERE i.monthlyGoalUuid = :monthlyGoalUuid")
  int deleteAllByMonthlyGoalUuid(@Param("monthlyGoalUuid") CustomUuid monthlyGoalUuid);
}
