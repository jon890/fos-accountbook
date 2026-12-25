package com.bifos.accountbook.expense.domain.entity;

import com.bifos.accountbook.expense.domain.value.ExpenseStatus;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.value.CustomUuid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Table(
    name = "expenses",
    indexes = {
      @Index(name = "idx_family_uuid_date", columnList = "family_uuid,date"),
      @Index(name = "idx_category_uuid", columnList = "category_uuid"),
      @Index(name = "idx_expenses_family_updated", columnList = "family_uuid,updated_at"),
      @Index(
          name = "idx_expenses_family_payment_date",
          columnList = "family_uuid,payment_method_uuid,date")
    })
@EntityListeners(AuditingEntityListener.class)
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Expense {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, unique = true, length = 36)
  private CustomUuid uuid;

  /** 가족 연관관계 (JPA 연관관계 사용) LAZY 로딩으로 필요 시에만 로드 */
  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "family_uuid", referencedColumnName = "uuid", nullable = false)
  private Family family;

  /**
   * 가족 UUID (읽기 전용 — QueryDSL 서브쿼리에서 묵시적 JOIN 방지용) JPA 쓰기는 family 연관관계가 담당하므로 insertable/updatable
   * = false
   */
  @Getter(AccessLevel.NONE)
  @Column(name = "family_uuid", insertable = false, updatable = false, length = 36)
  private CustomUuid familyUuid;

  /** 카테고리 UUID (캐시 활용을 위해 연관관계 사용 안함) CategoryService의 캐시를 통해 조회 */
  @Column(name = "category_uuid", nullable = false, length = 36)
  private CustomUuid categoryUuid;

  @Column(name = "user_uuid", nullable = false, length = 36)
  private CustomUuid userUuid;

  /** 결제수단 UUID. 고르지 않았으면 null 이다. 이름은 복사하지 않는다. 합계와 무관해 고치기 전 값에는 담지 않는다 */
  @Column(name = "payment_method_uuid", length = 36)
  private CustomUuid paymentMethodUuid;

  /** 결제 금액. 환급을 적어도 바뀌지 않는다 */
  @Column(nullable = false, precision = 12, scale = 2)
  private BigDecimal amount;

  /** 돌려받은 금액의 합계. 0 이면 환급이 없다 */
  @Column(name = "refund_amount", nullable = false, precision = 12, scale = 2)
  @Builder.Default
  private BigDecimal refundAmount = BigDecimal.ZERO;

  /** 마지막으로 환급받은 날짜. 환급이 없으면 null 이다 */
  @Column(name = "refunded_on")
  private LocalDate refundedOn;

  @Column(columnDefinition = "TEXT")
  private String description;

  @Column(nullable = false)
  @Builder.Default
  private LocalDateTime date = LocalDateTime.now();

  @CreatedDate
  @Column(name = "created_at", nullable = false, updatable = false)
  private LocalDateTime createdAt;

  @LastModifiedDate
  @Column(name = "updated_at", nullable = false)
  private LocalDateTime updatedAt;

  /** 지출 상태 ExpenseStatusConverter가 자동으로 코드값으로 변환하여 DB에 저장합니다. */
  @Column(nullable = false, length = 20)
  @Builder.Default
  private ExpenseStatus status = ExpenseStatus.ACTIVE;

  /** 예산 계산에서 제외 여부 true인 경우 월별 예산 합계 계산에서 제외됩니다. */
  @Column(name = "exclude_from_budget", nullable = false)
  @Builder.Default
  private boolean excludeFromBudget = false;

  /** 이 지출을 만든 반복 지출 설정. 직접 등록한 지출은 NULL 이다. FK 는 없다. */
  @Column(name = "recurring_expense_uuid", length = 36)
  private String recurringExpenseUuid;

  /**
   * 반복 지출이 만든 달(YYYY-MM). DB 의 유일 키 (recurring_expense_uuid, year_month) 가 같은 달의 중복 생성을 막는다. 직접 등록한
   * 지출은 둘 다 NULL 이라 유일 키에 걸리지 않는다.
   */
  @Column(name = "`year_month`", length = 7)
  private String yearMonth;

  /**
   * JPA 연관관계 정책: - Family: @ManyToOne 사용 (ORM의 장점 활용) - Category: UUID만 사용 (CategoryService 캐시 활용)
   * - User: UUID만 사용 (복잡도 감소)
   */
  @PrePersist
  public void prePersist() {
    if (uuid == null) {
      uuid = CustomUuid.generate();
    }
  }

  // ========== 편의 메서드 ==========

  /** Family UUID 조회 (편의 메서드) */
  public CustomUuid getFamilyUuid() {
    // DB에서 로드된 경우 컬럼 필드 직접 반환 (LAZY 로딩 불필요)
    // Builder로 생성 직후(save 전/직후)에는 familyUuid 컬럼이 아직 null이므로 연관관계로 fallback
    if (this.familyUuid != null) {
      return this.familyUuid;
    }
    return family != null ? family.getUuid() : null;
  }

  /** 실부담액. 결제 금액에서 환급액을 뺀 값이고 저장하지 않는다. 지출 합계는 모두 이 값을 더한다 */
  public BigDecimal getNetAmount() {
    return amount.subtract(refundAmount);
  }

  // ========== 비즈니스 메서드 ==========

  /** 지출 정보 수정 */
  public void update(
      CustomUuid categoryUuid, BigDecimal amount, String description, LocalDateTime date) {
    if (categoryUuid != null) {
      this.categoryUuid = categoryUuid;
    }
    if (amount != null) {
      if (amount.compareTo(BigDecimal.ZERO) <= 0) {
        throw new IllegalArgumentException("금액은 0보다 커야 합니다");
      }
      this.amount = amount;
    }
    if (description != null) {
      this.description = description;
    }
    if (date != null) {
      this.date = date;
    }
  }

  /**
   * 환급액과 환급받은 날짜를 적는다. null 인 값은 보내지 않은 것으로 본다. 결제 금액도 함께 고치면 {@link #update} 를 먼저 부른다. 바뀐 결제 금액으로
   * 상한을 검사하기 때문이다.
   *
   * <p>환급액 0 은 환급을 지운다. 환급액만 보내면 저장된 값과 같을 때는 날짜를 유지하고, 다르면 오늘로 적는다.
   *
   * @param today 한국 시간 오늘. 환급받은 날짜의 상한이다
   * @throws BusinessException 환급액이 결제 금액보다 크면 INVALID_REFUND_AMOUNT, 환급받은 날짜가 미래이거나 환급이 없는데 날짜를 보내면
   *     INVALID_EXPENSE_DATE
   */
  public void updateRefund(BigDecimal refundAmount, LocalDate refundedOn, LocalDate today) {
    BigDecimal newRefundAmount = refundAmount != null ? refundAmount : this.refundAmount;

    if (refundedOn != null && newRefundAmount.signum() == 0) {
      throw new BusinessException(ErrorCode.INVALID_EXPENSE_DATE, "환급액이 없으면 환급받은 날짜를 적을 수 없습니다");
    }
    if (refundedOn != null && refundedOn.isAfter(today)) {
      throw new BusinessException(ErrorCode.INVALID_EXPENSE_DATE, "환급받은 날짜는 오늘까지만 적을 수 있습니다");
    }
    if (newRefundAmount.compareTo(this.amount) > 0) {
      throw new BusinessException(ErrorCode.INVALID_REFUND_AMOUNT);
    }

    if (newRefundAmount.signum() == 0) {
      this.refundedOn = null;
    } else if (refundedOn != null) {
      this.refundedOn = refundedOn;
    } else if (newRefundAmount.compareTo(this.refundAmount) != 0) {
      this.refundedOn = today;
    }
    this.refundAmount = newRefundAmount;
  }

  /** 결제수단을 바꾼다. null 이면 비운다 */
  public void changePaymentMethod(CustomUuid paymentMethodUuid) {
    this.paymentMethodUuid = paymentMethodUuid;
  }

  /** 예산 제외 여부 설정 */
  public void setExcludeFromBudget(boolean excludeFromBudget) {
    this.excludeFromBudget = excludeFromBudget;
  }

  /** 지출 삭제 (Soft Delete) */
  public void delete() {
    this.status = ExpenseStatus.DELETED;
  }
}
