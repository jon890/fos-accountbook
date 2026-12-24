package com.bifos.accountbook.expense.application.dto;

import com.bifos.accountbook.category.application.dto.CategoryInfo;
import com.bifos.accountbook.expense.domain.entity.Expense;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExpenseResponse {

  private String uuid;
  private String familyUuid;

  /** 등록한 사용자. 이름과 사진은 담지 않는다. 화면이 구성원 목록에서 찾고, 가족을 떠난 구성원은 목록에 없다. */
  private String userUuid;

  private String categoryUuid;
  private CategoryInfo category;

  /** 결제 금액 */
  private BigDecimal amount;

  /** 돌려받은 금액의 합계. 환급이 없으면 0 이다 */
  private BigDecimal refundAmount;

  /** 마지막으로 환급받은 날짜. 환급이 없으면 null 이다 */
  private LocalDate refundedOn;

  /** 실부담액. 결제 금액에서 환급액을 뺀 값이다 */
  private BigDecimal netAmount;

  private String description;
  private LocalDateTime date;
  private boolean excludeFromBudget;

  /** 결제수단. 고르지 않았으면 null 이다 */
  private String paymentMethodUuid;

  /** 결제수단의 지금 이름. 삭제한 결제수단의 이름도 준다. 고르지 않았으면 null 이다 */
  private String paymentMethodName;

  /** 이 지출을 만든 반복 지출 템플릿. 직접 등록한 지출이면 null 이다 */
  private String recurringExpenseUuid;

  private LocalDateTime createdAt;
  private LocalDateTime updatedAt;

  /**
   * Expense 엔티티로부터 응답 생성 (카테고리 정보 포함)
   *
   * @param expense 지출 엔티티
   * @param category 카테고리 정보 (CategoryService의 캐시에서 조회)
   * @param paymentMethodName 결제수단 이름. 없으면 null
   * @return ExpenseResponse
   */
  public static ExpenseResponse from(
      Expense expense, CategoryInfo category, String paymentMethodName) {
    return ExpenseResponse.builder()
        .uuid(expense.getUuid().getValue())
        .familyUuid(expense.getFamilyUuid().getValue())
        .userUuid(expense.getUserUuid().getValue())
        .categoryUuid(expense.getCategoryUuid().getValue())
        .category(category)
        .amount(expense.getAmount())
        .refundAmount(expense.getRefundAmount())
        .refundedOn(expense.getRefundedOn())
        .netAmount(expense.getNetAmount())
        .description(expense.getDescription())
        .date(expense.getDate())
        .excludeFromBudget(expense.isExcludeFromBudget())
        .paymentMethodUuid(
            expense.getPaymentMethodUuid() != null
                ? expense.getPaymentMethodUuid().getValue()
                : null)
        .paymentMethodName(paymentMethodName)
        .recurringExpenseUuid(expense.getRecurringExpenseUuid())
        .createdAt(expense.getCreatedAt())
        .updatedAt(expense.getUpdatedAt())
        .build();
  }

  /**
   * Expense 엔티티로부터 응답 생성 (카테고리 정보 제외)
   *
   * @param expense 지출 엔티티
   * @param paymentMethodName 결제수단 이름. 없으면 null
   * @return ExpenseResponse
   */
  public static ExpenseResponse fromWithoutCategory(Expense expense, String paymentMethodName) {
    return ExpenseResponse.builder()
        .uuid(expense.getUuid().getValue())
        .familyUuid(expense.getFamilyUuid().getValue())
        .userUuid(expense.getUserUuid().getValue())
        .categoryUuid(expense.getCategoryUuid().getValue())
        .amount(expense.getAmount())
        .refundAmount(expense.getRefundAmount())
        .refundedOn(expense.getRefundedOn())
        .netAmount(expense.getNetAmount())
        .description(expense.getDescription())
        .date(expense.getDate())
        .excludeFromBudget(expense.isExcludeFromBudget())
        .paymentMethodUuid(
            expense.getPaymentMethodUuid() != null
                ? expense.getPaymentMethodUuid().getValue()
                : null)
        .paymentMethodName(paymentMethodName)
        .recurringExpenseUuid(expense.getRecurringExpenseUuid())
        .createdAt(expense.getCreatedAt())
        .updatedAt(expense.getUpdatedAt())
        .build();
  }
}
