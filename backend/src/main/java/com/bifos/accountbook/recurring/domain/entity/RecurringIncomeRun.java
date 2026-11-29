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

  @Column(name = "processed_date", nullable = false, updatable = false)
  private LocalDate processedDate;

  public RecurringIncomeRun(RecurringIncome income, YearMonth yearMonth, LocalDate processedDate) {
    this.recurringIncomeUuid = income.getUuid();
    this.yearMonth = yearMonth.toString();
    this.familyUuid = income.getFamilyUuid();
    this.processedDate = processedDate;
  }
}
