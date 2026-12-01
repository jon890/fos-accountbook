package com.bifos.accountbook.monthlygoal.domain.repository;

import com.bifos.accountbook.monthlygoal.domain.entity.MonthlyGoal;
import com.bifos.accountbook.monthlygoal.domain.entity.MonthlyGoalItem;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

/** 월 목표 저장소 (ADR-B30). */
public interface MonthlyGoalRepository {

  Optional<MonthlyGoal> findByFamilyUuidAndMonth(CustomUuid familyUuid, YearMonth month);

  MonthlyGoal save(MonthlyGoal goal);

  /** 목표의 항목을 저장한 순서로 읽는다. */
  List<MonthlyGoalItem> findItems(CustomUuid monthlyGoalUuid);

  /** 목표의 항목을 모두 지운다. 같은 카테고리를 다시 넣을 수 있게 바로 DB 에 반영한다. */
  void deleteItems(CustomUuid monthlyGoalUuid);

  void saveItems(List<MonthlyGoalItem> items);
}
