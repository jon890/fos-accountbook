package com.bifos.accountbook.recurring.domain.entity;

import com.bifos.accountbook.recurring.domain.value.RecurringIncomeSchedule;
import com.bifos.accountbook.recurring.domain.value.RecurringIncomeStatus;
import com.bifos.accountbook.shared.value.CustomUuid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Table(
    name = "recurring_incomes",
    indexes =
        @Index(name = "idx_recurring_incomes_family_status", columnList = "family_uuid,status"))
@EntityListeners(AuditingEntityListener.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecurringIncome {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, unique = true, length = 36, updatable = false)
  private CustomUuid uuid;

  @Column(name = "family_uuid", nullable = false, length = 36, updatable = false)
  private CustomUuid familyUuid;

  @Column(name = "category_uuid", nullable = false, length = 36)
  private CustomUuid categoryUuid;

  @Column(name = "user_uuid", nullable = false, length = 36, updatable = false)
  private CustomUuid userUuid;

  @Column(nullable = false, length = 100)
  private String name;

  @Column(nullable = false, precision = 12, scale = 2)
  private BigDecimal amount;

  @Column(name = "day_of_month", nullable = false, columnDefinition = "TINYINT")
  private int dayOfMonth;

  @Column(name = "effective_from", nullable = false)
  private LocalDate effectiveFrom;

  @Column(nullable = false, length = 20)
  private RecurringIncomeStatus status;

  @CreatedDate
  @Column(name = "created_at", nullable = false, updatable = false)
  private LocalDateTime createdAt;

  @LastModifiedDate
  @Column(name = "updated_at", nullable = false)
  private LocalDateTime updatedAt;

  @Builder
  private RecurringIncome(
      CustomUuid familyUuid,
      CustomUuid categoryUuid,
      CustomUuid userUuid,
      String name,
      BigDecimal amount,
      RecurringIncomeSchedule schedule,
      LocalDate effectiveFrom) {
    this.familyUuid = familyUuid;
    this.categoryUuid = categoryUuid;
    this.userUuid = userUuid;
    this.name = name;
    this.amount = amount;
    this.dayOfMonth = schedule.storedDay();
    this.effectiveFrom = effectiveFrom;
    this.status = RecurringIncomeStatus.ACTIVE;
  }

  @PrePersist
  void assignUuid() {
    this.uuid = CustomUuid.generate();
  }

  public void update(
      CustomUuid categoryUuid,
      String name,
      BigDecimal amount,
      RecurringIncomeSchedule schedule,
      LocalDate newEffectiveFrom) {
    if (categoryUuid != null) {
      this.categoryUuid = categoryUuid;
    }
    if (name != null) {
      this.name = name;
    }
    if (amount != null) {
      this.amount = amount;
    }
    if (schedule != null && schedule.storedDay() != dayOfMonth) {
      this.dayOfMonth = schedule.storedDay();
      this.effectiveFrom = newEffectiveFrom;
    }
  }

  public void end() {
    this.status = RecurringIncomeStatus.ENDED;
  }
}
