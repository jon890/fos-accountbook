package com.bifos.accountbook.notification.infra.repository.jpa;

import com.bifos.accountbook.notification.domain.entity.Notification;
import com.bifos.accountbook.notification.domain.value.NotificationType;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Notification JPA Repository Spring Data JPA 인터페이스 (Infrastructure Layer) */
public interface NotificationJpaRepository extends JpaRepository<Notification, Long> {

  Optional<Notification> findByNotificationUuid(CustomUuid notificationUuid);

  @Query(
      "SELECT n FROM Notification n "
          + "WHERE n.familyUuid = :familyUuid "
          + "ORDER BY n.createdAt DESC")
  List<Notification> findAllByFamilyUuidOrderByCreatedAtDesc(
      @Param("familyUuid") CustomUuid familyUuid);

  @Query(
      "SELECT n FROM Notification n "
          + "WHERE n.userUuid = :userUuid "
          + "ORDER BY n.createdAt DESC")
  List<Notification> findAllByUserUuidOrderByCreatedAtDesc(@Param("userUuid") CustomUuid userUuid);

  @Query(
      "SELECT COUNT(n) FROM Notification n "
          + "WHERE n.familyUuid = :familyUuid AND n.isRead = false")
  long countByFamilyUuidAndIsReadFalse(@Param("familyUuid") CustomUuid familyUuid);

  @Query(
      "SELECT COUNT(n) FROM Notification n " + "WHERE n.userUuid = :userUuid AND n.isRead = false")
  long countByUserUuidAndIsReadFalse(@Param("userUuid") CustomUuid userUuid);

  @Query(
      "SELECT COUNT(n) > 0 FROM Notification n "
          + "WHERE n.familyUuid = :familyUuid "
          + "AND n.type = :type "
          + "AND n.yearMonth = :yearMonth")
  boolean existsByFamilyUuidAndTypeAndYearMonth(
      @Param("familyUuid") CustomUuid familyUuid,
      @Param("type") NotificationType type,
      @Param("yearMonth") String yearMonth);

  @Query(
      "SELECT n FROM Notification n "
          + "WHERE n.familyUuid = :familyUuid "
          + "AND n.type = :type "
          + "ORDER BY n.createdAt DESC")
  List<Notification> findAllByFamilyUuidAndType(
      @Param("familyUuid") CustomUuid familyUuid, @Param("type") NotificationType type);

  @Query(
      "SELECT n FROM Notification n "
          + "WHERE n.familyUuid = :familyUuid "
          + "AND n.userUuid = :userUuid "
          + "ORDER BY n.createdAt DESC")
  List<Notification> findAllByFamilyUuidAndUserUuidOrderByCreatedAtDesc(
      @Param("familyUuid") CustomUuid familyUuid, @Param("userUuid") CustomUuid userUuid);

  @Query(
      "SELECT COUNT(n) FROM Notification n "
          + "WHERE n.familyUuid = :familyUuid "
          + "AND n.userUuid = :userUuid "
          + "AND n.isRead = false")
  long countByFamilyUuidAndUserUuidAndIsReadFalse(
      @Param("familyUuid") CustomUuid familyUuid, @Param("userUuid") CustomUuid userUuid);

  @Query(
      "SELECT n FROM Notification n "
          + "WHERE n.familyUuid = :familyUuid "
          + "AND n.userUuid = :userUuid "
          + "AND n.isRead = false")
  List<Notification> findAllByFamilyUuidAndUserUuidAndIsReadFalse(
      @Param("familyUuid") CustomUuid familyUuid, @Param("userUuid") CustomUuid userUuid);

  Optional<Notification> findByFamilyUuidAndUserUuidAndTypeAndProcessedDate(
      CustomUuid familyUuid, CustomUuid userUuid, NotificationType type, LocalDate processedDate);

  @Modifying(flushAutomatically = true)
  @Query("UPDATE Notification n SET n.message = :message WHERE n.id = :id")
  void updateMessage(@Param("id") Long id, @Param("message") String message);

  @Modifying
  @Query("DELETE FROM Notification n WHERE n.createdAt < :dateTime")
  void deleteByCreatedAtBefore(@Param("dateTime") LocalDateTime dateTime);
}
