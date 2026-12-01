package com.bifos.accountbook.monthlygoal.domain.entity;

import com.bifos.accountbook.shared.value.CustomUuid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import java.time.YearMonth;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * 가족의 한 달 목표 머리 행 (ADR-B30). 달 버전과 확정한 사람을 갖고, 카테고리별 금액은 {@link MonthlyGoalItem} 이 갖는다. 목표를 한 번도
 * 저장하지 않은 달은 행이 없고 버전 0 으로 읽는다.
 */
@Entity
@Table(
    name = "monthly_goals",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uq_monthly_goals_family_month",
            columnNames = {"family_uuid", "`year_month`"}))
@EntityListeners(AuditingEntityListener.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class MonthlyGoal {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, unique = true, length = 36, updatable = false)
  private CustomUuid uuid;

  @Column(name = "family_uuid", nullable = false, length = 36, updatable = false)
  private CustomUuid familyUuid;

  @Column(name = "`year_month`", nullable = false, length = 7, updatable = false)
  private String yearMonth;

  @Column(nullable = false)
  private int version;

  @Column(name = "confirmed_by_user_uuid", nullable = false, length = 36)
  private CustomUuid confirmedByUserUuid;

  @Column(name = "confirmed_at", nullable = false)
  private LocalDateTime confirmedAt;

  @CreatedDate
  @Column(name = "created_at", nullable = false, updatable = false)
  private LocalDateTime createdAt;

  @LastModifiedDate
  @Column(name = "updated_at", nullable = false)
  private LocalDateTime updatedAt;

  @PrePersist
  void prePersist() {
    if (uuid == null) {
      uuid = CustomUuid.generate();
    }
  }

  /** 처음 저장하는 달의 목표. 버전은 1 이다. */
  public static MonthlyGoal first(
      CustomUuid familyUuid, YearMonth month, CustomUuid userUuid, LocalDateTime confirmedAt) {
    return MonthlyGoal.builder()
        .familyUuid(familyUuid)
        .yearMonth(month.toString())
        .version(1)
        .confirmedByUserUuid(userUuid)
        .confirmedAt(confirmedAt)
        .build();
  }

  /** 다시 확정한다. 버전이 1 오른다. */
  public void confirmAgain(CustomUuid userUuid, LocalDateTime confirmedAt) {
    this.version += 1;
    this.confirmedByUserUuid = userUuid;
    this.confirmedAt = confirmedAt;
  }
}
