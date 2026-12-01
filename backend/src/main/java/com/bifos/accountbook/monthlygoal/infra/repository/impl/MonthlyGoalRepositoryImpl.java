package com.bifos.accountbook.monthlygoal.infra.repository.impl;

import com.bifos.accountbook.monthlygoal.domain.entity.MonthlyGoal;
import com.bifos.accountbook.monthlygoal.domain.entity.MonthlyGoalItem;
import com.bifos.accountbook.monthlygoal.domain.repository.MonthlyGoalRepository;
import com.bifos.accountbook.monthlygoal.infra.repository.jpa.MonthlyGoalItemJpaRepository;
import com.bifos.accountbook.monthlygoal.infra.repository.jpa.MonthlyGoalJpaRepository;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class MonthlyGoalRepositoryImpl implements MonthlyGoalRepository {

  private final MonthlyGoalJpaRepository goalJpaRepository;
  private final MonthlyGoalItemJpaRepository itemJpaRepository;

  @Override
  public Optional<MonthlyGoal> findByFamilyUuidAndMonth(CustomUuid familyUuid, YearMonth month) {
    return goalJpaRepository.findByFamilyUuidAndYearMonth(familyUuid, month.toString());
  }

  @Override
  public MonthlyGoal save(MonthlyGoal goal) {
    return goalJpaRepository.saveAndFlush(goal);
  }

  @Override
  public List<MonthlyGoalItem> findItems(CustomUuid monthlyGoalUuid) {
    return itemJpaRepository.findAllByMonthlyGoalUuidOrderByIdAsc(monthlyGoalUuid);
  }

  @Override
  public void deleteItems(CustomUuid monthlyGoalUuid) {
    itemJpaRepository.deleteAllByMonthlyGoalUuid(monthlyGoalUuid);
  }

  @Override
  public void saveItems(List<MonthlyGoalItem> items) {
    itemJpaRepository.saveAll(items);
  }
}
