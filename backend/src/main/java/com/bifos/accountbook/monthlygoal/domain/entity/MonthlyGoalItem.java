package com.bifos.accountbook.monthlygoal.domain.entity;

import com.bifos.accountbook.shared.value.CustomUuid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 월 목표의 카테고리 한 줄 (ADR-B30). 카테고리는 UUID 로만 잇고, 카테고리를 지워도 줄은 남는다. */
@Entity
@Table(
    name = "monthly_goal_items",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uq_monthly_goal_items_goal_category",
            columnNames = {"monthly_goal_uuid", "category_uuid"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class MonthlyGoalItem {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, unique = true, length = 36, updatable = false)
  private CustomUuid uuid;

  @Column(name = "monthly_goal_uuid", nullable = false, length = 36, updatable = false)
  private CustomUuid monthlyGoalUuid;

  @Column(name = "category_uuid", nullable = false, length = 36, updatable = false)
  private CustomUuid categoryUuid;

  @Column(nullable = false, precision = 15, scale = 2, updatable = false)
  private BigDecimal amount;

  @Column(nullable = false, length = 200, updatable = false)
  private String reason;

  @PrePersist
  void prePersist() {
    if (uuid == null) {
      uuid = CustomUuid.generate();
    }
  }
}
