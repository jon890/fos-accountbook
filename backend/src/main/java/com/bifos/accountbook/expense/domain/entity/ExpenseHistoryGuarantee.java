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
 * <p>행이 없거나 물은 시각이 이 시각보다 이르면 시각 당시 합계를 내지 않는다. 운영에서 기록하고 지우는 방법은 이 주석이 갖는다.
 *
 * <p>이력을 남기는 버전으로 모든 쓰기 인스턴스를 바꾼 것을 확인한 뒤 한 번 넣는다. 시각은 애플리케이션 Clock(JVM 기본 시간대)의 지역 시각이다. DB 의
 * NOW() 는 세션 시간대가 다를 수 있어 쓰지 않는다.
 *
 * <pre>
 * INSERT INTO expense_history_guarantees (id, started_at)
 * VALUES (1, '전환을 확인한 뒤의 JVM 시간대 시각');
 * </pre>
 *
 * <p>이력을 남기지 않는 버전으로 되돌리면 아래로 보장을 멈춘다. 다시 배포한 뒤 새 시각으로 넣는다.
 *
 * <pre>
 * DELETE FROM expense_history_guarantees WHERE id = 1;
 * </pre>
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
