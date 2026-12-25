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

/** 가져온 카드 구매 하나와 연결한 기록. 처음 읽은 값을 그대로 두며, 연결한 지출을 고치거나 지워도 바꾸지 않는다 (ADR-B32). */
@Entity
@Table(
    name = "card_transactions",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uq_card_transactions_family_number",
            columnNames = {"family_uuid", "transaction_number"}),
    indexes = {
      @Index(
          name = "idx_card_transactions_family_date",
          columnList = "family_uuid,transaction_date"),
      @Index(name = "idx_card_transactions_record", columnList = "record_type,record_uuid")
    })
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CardTransaction {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, unique = true, length = 36)
  private CustomUuid uuid;

  @Column(name = "family_uuid", nullable = false, length = 36)
  private CustomUuid familyUuid;

  /** 가져온 사람. */
  @Column(name = "user_uuid", nullable = false, length = 36)
  private CustomUuid userUuid;

  /** 가족 안에서 유일한 거래 번호. 형식을 바꾸면 저장한 거래를 알아보지 못한다 (ADR-B32). */
  @Column(name = "transaction_number", nullable = false, length = 100)
  private String transactionNumber;

  @Column(name = "card_company", nullable = false, length = 20)
  private String cardCompany;

  @Column(name = "approval_number", length = 12)
  private String approvalNumber;

  /** 화면에 보이는 카드 번호 끝 네 자리. 가려진 자리는 * 다 */
  @Column(name = "card_ref", length = 4, columnDefinition = "CHAR(4)")
  private String cardRef;

  @Column(name = "transaction_date", nullable = false)
  private LocalDate transactionDate;

  @Column(name = "transaction_time")
  private LocalTime transactionTime;

  @Column(nullable = false, precision = 12, scale = 2)
  private BigDecimal amount;

  @Column(name = "foreign_currency", length = 3, columnDefinition = "CHAR(3)")
  private String foreignCurrency;

  @Column(name = "foreign_amount", precision = 15, scale = 3)
  private BigDecimal foreignAmount;

  @Column(nullable = false, length = 200)
  private String merchant;

  @Column(name = "record_type", nullable = false, length = 20)
  private CardRecordType recordType;

  /** 연결한 지출이나 할부의 UUID. FK 는 없고, 기록을 지워도 이 행은 남는다. */
  @Column(name = "record_uuid", nullable = false, length = 36)
  private CustomUuid recordUuid;

  /** 가져오기가 그 기록을 새로 만들었으면 참, 있던 기록에 연결했으면 거짓 */
  @Column(name = "created_record", nullable = false)
  private boolean createdRecord;

  /** 이미 저장된 거래를 다르게 읽어 더한 행. 연결된 금액을 더할 때 뺀다 */
  @Column(name = "other_reading", nullable = false)
  private boolean otherReading;

  /** 같은 요청에서 끝낸 취소의 closed_at 과 같은 값이다 */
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
        transactionDate,
        transactionTime,
        amount,
        foreignCurrency == null ? null : new ForeignAmount(foreignCurrency, foreignAmount),
        merchant);
  }
}
