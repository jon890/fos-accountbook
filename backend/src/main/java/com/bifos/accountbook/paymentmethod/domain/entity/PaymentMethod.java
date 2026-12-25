package com.bifos.accountbook.paymentmethod.domain.entity;

import com.bifos.accountbook.paymentmethod.domain.value.PaymentMethodName;
import com.bifos.accountbook.paymentmethod.domain.value.PaymentMethodStatus;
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
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/** 가족이 함께 쓰는 결제수단. 지출은 이름을 복사하지 않고 UUID 로 가리키므로, 지워도 행이 남아 지난 지출에 이름을 준다. */
@Entity
@Table(
    name = "payment_methods",
    indexes = {
      @Index(name = "idx_payment_methods_family_status", columnList = "family_uuid,status")
    })
@EntityListeners(AuditingEntityListener.class)
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentMethod {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, unique = true, length = 36)
  private CustomUuid uuid;

  @Column(name = "family_uuid", nullable = false, length = 36)
  private CustomUuid familyUuid;

  /** 가족의 활성 결제수단끼리 겹치지 않는다. 유일 키는 없고 서비스가 가족 행을 잠근 뒤 검사한다. */
  @Column(nullable = false, length = PaymentMethodName.MAX_LENGTH)
  private String name;

  @Column(nullable = false, length = 20)
  @Builder.Default
  private PaymentMethodStatus status = PaymentMethodStatus.ACTIVE;

  @CreatedDate
  @Column(name = "created_at", nullable = false, updatable = false)
  private LocalDateTime createdAt;

  @LastModifiedDate
  @Column(name = "updated_at", nullable = false)
  private LocalDateTime updatedAt;

  @PrePersist
  public void prePersist() {
    if (uuid == null) {
      uuid = CustomUuid.generate();
    }
  }

  // ========== 비즈니스 메서드 ==========

  public boolean isActive() {
    return status == PaymentMethodStatus.ACTIVE;
  }

  public void rename(PaymentMethodName name) {
    this.name = name.value();
  }

  /** 지운 결제수단을 새로 받은 표기로 되살린다. */
  public void restore(PaymentMethodName name) {
    this.name = name.value();
    this.status = PaymentMethodStatus.ACTIVE;
  }

  public void delete() {
    this.status = PaymentMethodStatus.DELETED;
  }
}
