package com.bifos.accountbook.expense.domain.repository;

import java.time.LocalDateTime;
import java.util.Optional;

/** 지출 이력 보장 시작 시각 저장소 (ADR-B31). */
public interface ExpenseHistoryGuaranteeRepository {

  /** 보장 시작 시각. 기록하지 않았거나 롤백으로 지웠으면 비어 있다. */
  Optional<LocalDateTime> findStartedAt();

  /** 보장 시작 시각을 기록한다. 이미 있으면 바꾼다. */
  void start(LocalDateTime startedAt);

  /** 보장을 중단한다. */
  void stop();
}
