package com.bifos.accountbook.notification.domain.entity;

import com.bifos.accountbook.notification.domain.value.NotificationType;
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
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicUpdate;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/** 알림 엔티티 예산 경고, 예산 초과 등 사용자에게 보낼 알림을 저장합니다. */
@Entity
@Table(
    name = "notifications",
    indexes = {
      @Index(name = "idx_family_uuid", columnList = "family_uuid"),
      @Index(name = "idx_family_type_month", columnList = "family_uuid,type,alert_month"),
      @Index(name = "idx_family_user_created", columnList = "family_uuid,user_uuid,created_at"),
      @Index(name = "idx_user_is_read", columnList = "user_uuid,is_read")
    },
    uniqueConstraints =
        @UniqueConstraint(
            name = "uq_notifications_daily",
            columnNames = {"family_uuid", "user_uuid", "type", "processed_date"}))
@EntityListeners(AuditingEntityListener.class)
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@DynamicUpdate // 읽음 처리와 일별 알림의 메시지 갱신이 서로의 칸을 덮지 않게 바뀐 칸만 UPDATE 한다
public class Notification {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "notification_uuid", nullable = false, unique = true, length = 36)
  private CustomUuid notificationUuid;

  @Column(name = "family_uuid", nullable = false, length = 36)
  private CustomUuid familyUuid;

  /** 받는 구성원. 예전 행에는 NULL 이 있고, 그런 행은 사용자별 목록에 나오지 않는다. */
  @Column(name = "user_uuid", length = 36)
  private CustomUuid userUuid;

  /** 알림 타입 NotificationTypeConverter가 자동으로 코드값으로 변환하여 DB에 저장합니다. */
  @Column(nullable = false, length = 50)
  private NotificationType type;

  @Column(nullable = false, length = 200)
  private String title;

  @Column(nullable = false, columnDefinition = "TEXT")
  private String message;

  @Column(name = "reference_uuid", length = 36)
  private CustomUuid referenceUuid;

  @Column(name = "reference_type", length = 50)
  private String referenceType;

  /**
   * 알림 연월 (YYYY-MM). 납부 예정 알림은 납부 달이 아니라 보낸 날의 달이다. 예산 알림은 (가족, 받는 사람, 종류, 이 값)이 같으면 애플리케이션이 다시 만들지
   * 않는다. idx_family_type_month 는 조회용이고 유일 키가 아니다.
   */
  @Column(name = "alert_month", nullable = false, length = 7)
  private String yearMonth;

  /**
   * 반복 지출·수입 알림의 실제 처리일, 납부 예정 알림을 보낸 날(한국 업무 날짜). 예산 알림은 NULL 이라 uq_notifications_daily 에 걸리지 않는다.
   */
  @Column(name = "processed_date")
  private LocalDate processedDate;

  @Column(name = "is_read", nullable = false)
  @Builder.Default
  private Boolean isRead = false;

  @CreatedDate
  @Column(name = "created_at", nullable = false, updatable = false)
  private LocalDateTime createdAt;

  @PrePersist
  public void prePersist() {
    if (notificationUuid == null) {
      notificationUuid = CustomUuid.generate();
    }
    // createdAt은 JPA Auditing이 자동 관리
  }

  // ========== 비즈니스 메서드 ==========

  /** 알림을 읽음 처리합니다. */
  public void markAsRead() {
    this.isRead = true;
  }

  /** 알림을 미읽음 처리합니다. */
  public void markAsUnread() {
    this.isRead = false;
  }

  /** YearMonth로부터 yearMonth 문자열을 생성합니다. */
  public static String formatYearMonth(YearMonth yearMonth) {
    return yearMonth.format(DateTimeFormatter.ofPattern("yyyy-MM"));
  }

  /** LocalDateTime으로부터 yearMonth 문자열을 생성합니다. */
  public static String formatYearMonth(LocalDateTime dateTime) {
    return formatYearMonth(YearMonth.from(dateTime));
  }
}
