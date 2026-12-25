package com.bifos.accountbook.recurring.domain.entity;

import com.bifos.accountbook.shared.value.CustomUuid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;
import java.time.YearMonth;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 반복 수입 설정이 한 달에 한 번 성공한 기록. 만든 수입을 지워도 남아 그달에 다시 만들지 않는다 (ADR-B28). */
@Entity
@Table(
    name = "recurring_income_runs",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uq_recurring_income_runs_setting_month",
            columnNames = {"recurring_income_uuid", "`year_month`"}),
    indexes =
        @Index(
            name = "idx_recurring_income_runs_family_date",
            columnList = "family_uuid,processed_date"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecurringIncomeRun {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "recurring_income_uuid", nullable = false, length = 36, updatable = false)
  private CustomUuid recurringIncomeUuid;

  @Column(name = "`year_month`", nullable = false, length = 7, updatable = false)
  private String yearMonth;

  @Column(name = "family_uuid", nullable = false, length = 36, updatable = false)
  private CustomUuid familyUuid;

  /** 실제로 기록한 한국 업무 날짜. 예정일과 다를 수 있다. */
  @Column(name = "processed_date", nullable = false, updatable = false)
  private LocalDate processedDate;

  public RecurringIncomeRun(RecurringIncome income, YearMonth yearMonth, LocalDate processedDate) {
    this.recurringIncomeUuid = income.getUuid();
    this.yearMonth = yearMonth.toString();
    this.familyUuid = income.getFamilyUuid();
    this.processedDate = processedDate;
  }
}
