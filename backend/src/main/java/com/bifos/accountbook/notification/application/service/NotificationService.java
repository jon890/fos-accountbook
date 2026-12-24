package com.bifos.accountbook.notification.application.service;

import com.bifos.accountbook.family.application.access.FamilyUuid;
import com.bifos.accountbook.family.application.access.FamilyValidationService;
import com.bifos.accountbook.family.application.access.UserUuid;
import com.bifos.accountbook.family.application.access.ValidateFamilyAccess;
import com.bifos.accountbook.notification.application.dto.NotificationListResponse;
import com.bifos.accountbook.notification.application.dto.NotificationResponse;
import com.bifos.accountbook.notification.domain.entity.Notification;
import com.bifos.accountbook.notification.domain.repository.NotificationRepository;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 알림 서비스 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NotificationService {

  private final NotificationRepository notificationRepository;
  private final FamilyValidationService familyValidationService;

  /** 가족의 모든 알림 조회 (현재 사용자 기준) 가족의 알림이지만 현재 사용자에게 전달된 알림만 조회합니다. */
  @ValidateFamilyAccess
  public NotificationListResponse getFamilyNotifications(
      @UserUuid CustomUuid userUuid, @FamilyUuid CustomUuid familyUuid) {
    // 현재 사용자의 알림 목록 조회 (가족 내에서)
    List<Notification> notifications =
        notificationRepository.findByFamilyAndUser(familyUuid, userUuid);

    long unreadCount =
        notifications.stream().filter(n -> !Boolean.TRUE.equals(n.getIsRead())).count();

    List<NotificationResponse> responses =
        notifications.stream().map(NotificationResponse::from).collect(Collectors.toList());

    return NotificationListResponse.of(responses, unreadCount);
  }

  /** 알림 상세 조회. 현재 사용자의 알림만 조회합니다. */
  public NotificationResponse getNotification(CustomUuid userUuid, String notificationUuid) {
    CustomUuid notificationCustomUuid = CustomUuid.from(notificationUuid);

    Notification notification =
        notificationRepository
            .findByNotificationUuid(notificationCustomUuid)
            .orElseThrow(
                () ->
                    new BusinessException(ErrorCode.NOTIFICATION_NOT_FOUND)
                        .addParameter("notificationUuid", notificationUuid));

    // 권한 확인
    familyValidationService.validateFamilyAccess(userUuid, notification.getFamilyUuid());
    validateRecipient(userUuid, notification);

    return NotificationResponse.from(notification);
  }

  /** 알림 읽음 처리 현재 사용자의 알림만 읽음 처리합니다. */
  @ValidateFamilyAccess
  @Transactional
  public NotificationResponse markAsRead(
      @UserUuid CustomUuid userUuid, @FamilyUuid CustomUuid familyUuid, String notificationUuid) {
    CustomUuid notificationCustomUuid = CustomUuid.from(notificationUuid);

    Notification notification =
        notificationRepository
            .findByNotificationUuid(notificationCustomUuid)
            .orElseThrow(
                () ->
                    new BusinessException(ErrorCode.NOTIFICATION_NOT_FOUND)
                        .addParameter("notificationUuid", notificationUuid));

    // 알림이 해당 가족에 속하는지 확인
    if (!notification.getFamilyUuid().equals(familyUuid)) {
      throw new BusinessException(ErrorCode.ACCESS_DENIED)
          .addParameter("notificationUuid", notificationUuid);
    }

    // 현재 사용자의 알림인지 확인
    validateRecipient(userUuid, notification);

    notification.markAsRead();

    return NotificationResponse.from(notification);
  }

  /** 현재 사용자에게 온 알림인지 확인. 받는 사람이 없는 레거시 알림도 거부합니다. */
  private static void validateRecipient(CustomUuid userUuid, Notification notification) {
    if (!userUuid.equals(notification.getUserUuid())) {
      throw new BusinessException(ErrorCode.ACCESS_DENIED)
          .addParameter("notificationUuid", notification.getNotificationUuid().getValue());
    }
  }

  /** 알림이 속한 familyUuid 조회 (레거시 엔드포인트 하위호환용) */
  public CustomUuid resolveNotificationFamilyUuid(String notificationUuid) {
    return notificationRepository
        .findByNotificationUuid(CustomUuid.from(notificationUuid))
        .orElseThrow(
            () ->
                new BusinessException(ErrorCode.NOTIFICATION_NOT_FOUND)
                    .addParameter("notificationUuid", notificationUuid))
        .getFamilyUuid();
  }

  /** 가족의 모든 알림 읽음 처리 (현재 사용자 기준) 현재 사용자의 모든 알림만 읽음 처리합니다. */
  @ValidateFamilyAccess
  @Transactional
  public void markAllAsRead(@UserUuid CustomUuid userUuid, @FamilyUuid CustomUuid familyUuid) {
    List<Notification> notifications =
        notificationRepository.findUnreadByFamilyAndUser(familyUuid, userUuid);

    for (Notification notification : notifications) {
      notification.markAsRead();
    }
  }

  /** 읽지 않은 알림 수 조회 (현재 사용자 기준) 가족 내에서 현재 사용자의 읽지 않은 알림 수를 조회합니다. */
  @ValidateFamilyAccess
  public Long getUnreadCount(@UserUuid CustomUuid userUuid, @FamilyUuid CustomUuid familyUuid) {
    // 가족 내에서 현재 사용자의 읽지 않은 알림 수만 조회 - DB COUNT 쿼리로 최적화
    return notificationRepository.countUnreadByFamilyAndUser(familyUuid, userUuid);
  }
}
