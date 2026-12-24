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

/** 매달 정한 날에 수입을 만드는 설정. 종료해도 행은 ENDED 로 남는다 (ADR-B28). */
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

  /** 처음 등록한 사람. 자동으로 만든 수입의 등록자가 된다. */
  @Column(name = "user_uuid", nullable = false, length = 36, updatable = false)
  private CustomUuid userUuid;

  @Column(nullable = false, length = 100)
  private String name;

  @Column(nullable = false, precision = 12, scale = 2)
  private BigDecimal amount;

  /** 1~31 은 지정일, 0 은 말일이다. */
  @Column(name = "day_of_month", nullable = false, columnDefinition = "TINYINT")
  private int dayOfMonth;

  /** 지금 일정을 적용하기 시작하는 한국 업무 날짜. 등록하거나 일정을 바꾼 다음 날이다. */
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
