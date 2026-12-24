package com.bifos.accountbook.expense.domain.entity;

import com.bifos.accountbook.expense.domain.value.ExpenseStatus;
import com.bifos.accountbook.shared.value.CustomUuid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 지출을 고치거나 지우기 직전의 값 한 줄 (ADR-B31). 시각 당시 예산 합계를 되짚는 데만 쓰고 지우지 않는다. 설명 글은 담지 않는다.
 *
 * <p>내부 기록이라 uuid 를 두지 않는다. 같은 시각의 줄은 증가하는 id 순서로 이른 것을 고른다.
 */
@Entity
@Table(
    name = "expense_revisions",
    indexes = {
      @Index(
          name = "idx_expense_revisions_expense_changed",
          columnList = "expense_uuid,changed_at"),
      @Index(name = "idx_expense_revisions_family_changed", columnList = "family_uuid,changed_at")
    })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
@Builder
public class ExpenseRevision {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "expense_uuid", nullable = false, length = 36, updatable = false)
  private CustomUuid expenseUuid;

  @Column(name = "family_uuid", nullable = false, length = 36, updatable = false)
  private CustomUuid familyUuid;

  @Column(name = "changed_at", nullable = false, updatable = false)
  private LocalDateTime changedAt;

  @Column(nullable = false, precision = 15, scale = 2, updatable = false)
  private BigDecimal amount;

  @Column(name = "refund_amount", nullable = false, precision = 15, scale = 2, updatable = false)
  @Builder.Default
  private BigDecimal refundAmount = BigDecimal.ZERO;

  @Column(nullable = false, updatable = false)
  private LocalDateTime date;

  @Column(name = "category_uuid", nullable = false, length = 36, updatable = false)
  private CustomUuid categoryUuid;

  @Column(name = "exclude_from_budget", nullable = false, updatable = false)
  private boolean excludeFromBudget;

  @Column(nullable = false, length = 20, updatable = false)
  private ExpenseStatus status;

  /** 바꾸기 직전의 지출 값으로 한 줄을 만든다. */
  public static ExpenseRevision before(Expense expense, LocalDateTime changedAt) {
    return ExpenseRevision.builder()
        .expenseUuid(expense.getUuid())
        .familyUuid(expense.getFamilyUuid())
        .changedAt(changedAt)
        .amount(expense.getAmount())
        .refundAmount(expense.getRefundAmount())
        .date(expense.getDate())
        .categoryUuid(expense.getCategoryUuid())
        .excludeFromBudget(expense.isExcludeFromBudget())
        .status(expense.getStatus())
        .build();
  }
}
