package com.bifos.accountbook.notification.infra.repository.impl;

import com.bifos.accountbook.notification.domain.entity.Notification;
import com.bifos.accountbook.notification.domain.repository.NotificationRepository;
import com.bifos.accountbook.notification.domain.value.NotificationType;
import com.bifos.accountbook.notification.infra.repository.jpa.NotificationJpaRepository;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** NotificationRepository 구현체 JpaRepository를 내부적으로 사용하여 도메인 인터페이스 구현 */
@Repository
@RequiredArgsConstructor
public class NotificationRepositoryImpl implements NotificationRepository {

  private final NotificationJpaRepository jpaRepository;

  @Override
  public Notification save(Notification notification) {
    return jpaRepository.save(notification);
  }

  @Override
  public Optional<Notification> findByNotificationUuid(CustomUuid notificationUuid) {
    return jpaRepository.findByNotificationUuid(notificationUuid);
  }

  @Override
  public List<Notification> findByFamily(CustomUuid familyUuid) {
    return jpaRepository.findAllByFamilyUuidOrderByCreatedAtDesc(familyUuid);
  }

  @Override
  public List<Notification> findByUser(CustomUuid userUuid) {
    return jpaRepository.findAllByUserUuidOrderByCreatedAtDesc(userUuid);
  }

  @Override
  public long countUnreadByFamily(CustomUuid familyUuid) {
    return jpaRepository.countByFamilyUuidAndIsReadFalse(familyUuid);
  }

  @Override
  public long countUnreadByUser(CustomUuid userUuid) {
    return jpaRepository.countByUserUuidAndIsReadFalse(userUuid);
  }

  @Override
  public boolean existsByFamilyTypeAndMonth(
      CustomUuid familyUuid, NotificationType type, String yearMonth) {
    return jpaRepository.existsByFamilyUuidAndTypeAndYearMonth(familyUuid, type, yearMonth);
  }

  @Override
  public List<Notification> findByFamilyAndType(CustomUuid familyUuid, NotificationType type) {
    return jpaRepository.findAllByFamilyUuidAndType(familyUuid, type);
  }

  @Override
  public List<Notification> findByFamilyAndUser(CustomUuid familyUuid, CustomUuid userUuid) {
    return jpaRepository.findAllByFamilyUuidAndUserUuidOrderByCreatedAtDesc(familyUuid, userUuid);
  }

  @Override
  public List<Notification> findUnreadByFamilyAndUser(CustomUuid familyUuid, CustomUuid userUuid) {
    return jpaRepository.findAllByFamilyUuidAndUserUuidAndIsReadFalse(familyUuid, userUuid);
  }

  @Override
  public long countUnreadByFamilyAndUser(CustomUuid familyUuid, CustomUuid userUuid) {
    return jpaRepository.countByFamilyUuidAndUserUuidAndIsReadFalse(familyUuid, userUuid);
  }

  @Override
  public void deleteByCreatedAtBefore(LocalDateTime dateTime) {
    jpaRepository.deleteByCreatedAtBefore(dateTime);
  }

  @Override
  public Optional<Notification> findDaily(
      CustomUuid familyUuid, CustomUuid userUuid, NotificationType type, LocalDate processedDate) {
    return jpaRepository.findByFamilyUuidAndUserUuidAndTypeAndProcessedDate(
        familyUuid, userUuid, type, processedDate);
  }

  @Override
  public void updateMessage(Long id, String message) {
    jpaRepository.updateMessage(id, message);
  }
}
