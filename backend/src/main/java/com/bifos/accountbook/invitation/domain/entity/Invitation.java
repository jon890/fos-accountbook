package com.bifos.accountbook.invitation.domain.entity;

import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.invitation.domain.value.InvitationStatus;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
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
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

@Entity
@Table(
    name = "invitations",
    indexes = {
      @Index(name = "idx_token", columnList = "token"),
      @Index(name = "idx_family_uuid", columnList = "family_uuid")
    })
@EntityListeners(AuditingEntityListener.class)
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Invitation {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, unique = true, length = 36)
  private CustomUuid uuid;

  @Column(name = "family_uuid", nullable = false, length = 36)
  private CustomUuid familyUuid;

  @Column(name = "inviter_user_uuid", nullable = false, length = 36)
  private CustomUuid inviterUserUuid;

  /** 초대 링크에 넣는 무작위 영숫자 32자. */
  @Column(nullable = false, unique = true, length = 255)
  private String token;

  @Column(name = "expires_at", nullable = false)
  private LocalDateTime expiresAt;

  @Column(nullable = false, length = 50)
  @Builder.Default
  private InvitationStatus status = InvitationStatus.PENDING;

  @CreatedDate
  @Column(name = "created_at", nullable = false, updatable = false)
  private LocalDateTime createdAt;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(
      name = "family_uuid",
      referencedColumnName = "uuid",
      insertable = false,
      updatable = false)
  private Family family;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(
      name = "inviter_user_uuid",
      referencedColumnName = "uuid",
      insertable = false,
      updatable = false)
  private User inviter;

  @PrePersist
  public void prePersist() {
    if (uuid == null) {
      uuid = CustomUuid.generate();
    }
    // createdAt은 JPA Auditing이 자동 관리
  }

  // ========== 비즈니스 메서드 ==========

  /**
   * 초대 수락. 현재 시각은 호출하는 쪽이 주입한 Clock 에서 넘긴다(ADR-B21). 엔티티가 시스템 시계를 직접 읽지 않아 테스트에서 만료 경계를 고정할 수 있다.
   */
  public void accept(LocalDateTime now) {
    if (this.status != InvitationStatus.PENDING) {
      throw new IllegalStateException("수락할 수 없는 초대 상태입니다");
    }
    if (isExpired(now)) {
      throw new IllegalStateException("만료된 초대입니다");
    }
    this.status = InvitationStatus.ACCEPTED;
  }

  /** 초대 만료 여부 확인 */
  public boolean isExpired(LocalDateTime now) {
    return now.isAfter(this.expiresAt);
  }

  /** 초대 수락 가능 여부 확인 */
  public boolean canAccept(LocalDateTime now) {
    return this.status == InvitationStatus.PENDING && !isExpired(now);
  }
}
