package com.bifos.accountbook.cardimport.domain.entity;

import com.bifos.accountbook.cardimport.domain.value.CardFacts;
import com.bifos.accountbook.cardimport.domain.value.CardRecordType;
import com.bifos.accountbook.cardimport.domain.value.ForeignAmount;
import com.bifos.accountbook.shared.value.CustomUuid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 처리를 마친 카드 취소. 다음에 같은 취소를 읽어도 다시 묻지 않게 한다 (ADR-B32). */
@Entity
@Table(
    name = "card_cancellations",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uq_card_cancellations_family_number",
            columnNames = {"family_uuid", "transaction_number"}),
    indexes =
        @Index(
            name = "idx_card_cancellations_family_date",
            columnList = "family_uuid,cancellation_date"))
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CardCancellation {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, unique = true, length = 36)
  private CustomUuid uuid;

  @Column(name = "family_uuid", nullable = false, length = 36)
  private CustomUuid familyUuid;

  /** 끝냈다고 답한 사람. */
  @Column(name = "user_uuid", nullable = false, length = 36)
  private CustomUuid userUuid;

  @Column(name = "transaction_number", nullable = false, length = 100)
  private String transactionNumber;

  @Column(name = "card_company", nullable = false, length = 20)
  private String cardCompany;

  @Column(name = "approval_number", length = 12)
  private String approvalNumber;

  /** 화면에 보이는 카드 번호 끝 네 자리. 가려진 자리는 * 다 */
  @Column(name = "card_ref", length = 4, columnDefinition = "CHAR(4)")
  private String cardRef;

  @Column(name = "cancellation_date", nullable = false)
  private LocalDate cancellationDate;

  @Column(name = "cancellation_time")
  private LocalTime cancellationTime;

  @Column(nullable = false, precision = 12, scale = 2)
  private BigDecimal amount;

  @Column(name = "foreign_currency", length = 3, columnDefinition = "CHAR(3)")
  private String foreignCurrency;

  @Column(name = "foreign_amount", precision = 15, scale = 3)
  private BigDecimal foreignAmount;

  @Column(nullable = false, length = 200)
  private String merchant;

  /** 원래 구매의 기록. 모르거나 없으면 recordUuid 와 함께 null 이다 */
  @Column(name = "record_type", length = 20)
  private CardRecordType recordType;

  @Column(name = "record_uuid", length = 36)
  private CustomUuid recordUuid;

  /** 마지막으로 끝냈다고 답한 때 */
  @Column(name = "closed_at", nullable = false)
  private LocalDateTime closedAt;

  @Column(name = "created_at", nullable = false, updatable = false)
  private LocalDateTime createdAt;

  @PrePersist
  public void prePersist() {
    if (uuid == null) {
      uuid = CustomUuid.generate();
    }
  }

  /** 분류할 때 비교하는 값. */
  public CardFacts facts() {
    return new CardFacts(
        cardCompany,
        approvalNumber,
        cardRef,
        cancellationDate,
        cancellationTime,
        amount,
        foreignCurrency == null ? null : new ForeignAmount(foreignCurrency, foreignAmount),
        merchant);
  }

  // ========== 비즈니스 메서드 ==========

  /** 다시 물은 취소를 다시 끝낸다. */
  public void closeAgain(
      CustomUuid user, CardRecordType type, CustomUuid record, LocalDateTime at) {
    this.userUuid = user;
    this.recordType = type;
    this.recordUuid = record;
    this.closedAt = at;
  }

  /** 같은 취소를 다른 화면에서 읽었다. 새 거래 번호로 바꾸고 몰랐던 값만 채운다. */
  public void readAgain(String number, CardFacts read) {
    CardFacts filled = facts().filledFrom(read);
    this.transactionNumber = number;
    this.approvalNumber = filled.approvalNumber();
    this.cardRef = filled.cardRef();
    this.cancellationTime = filled.time();
    if (filled.foreignAmount() != null) {
      this.foreignCurrency = filled.foreignAmount().currency();
      this.foreignAmount = filled.foreignAmount().amount();
    }
  }
}
