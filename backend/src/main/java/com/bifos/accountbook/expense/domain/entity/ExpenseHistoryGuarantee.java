package com.bifos.accountbook.expense.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 지출 이력을 빠짐없이 남기기 시작한 시각 (ADR-B31). 단일 행이며 id 는 늘 1 이다.
 *
 * <p>운영에서 모든 쓰기 인스턴스를 이력을 남기는 버전으로 바꾼 뒤 한 번 기록하고, 이전 버전으로 되돌리면 지운다. 기록 방법은
 * backend/docs/data-schema.md 가 소유한다.
 */
@Entity
@Table(name = "expense_history_guarantees")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class ExpenseHistoryGuarantee {

  public static final short SINGLE_ID = 1;

  @Id private Short id;

  @Column(name = "started_at", nullable = false)
  private LocalDateTime startedAt;

  public static ExpenseHistoryGuarantee startedAt(LocalDateTime startedAt) {
    return new ExpenseHistoryGuarantee(SINGLE_ID, startedAt);
  }
}
