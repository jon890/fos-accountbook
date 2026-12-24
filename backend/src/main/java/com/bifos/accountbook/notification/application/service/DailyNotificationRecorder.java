package com.bifos.accountbook.notification.application.service;

import com.bifos.accountbook.family.domain.entity.FamilyMember;
import com.bifos.accountbook.family.domain.repository.FamilyMemberRepository;
import com.bifos.accountbook.notification.domain.entity.Notification;
import com.bifos.accountbook.notification.domain.repository.NotificationRepository;
import com.bifos.accountbook.notification.domain.value.NotificationType;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.LocalDate;
import java.time.YearMonth;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 활성 구성원마다 종류와 날짜별로 알림 한 행을 둔다. 같은 날 다시 부르면 메시지만 고치고 읽음 상태는 그대로 둔다.
 *
 * <p>가족을 잠근 트랜잭션 안에서 불러, 알림의 근거가 되는 기록과 같은 커밋에 남긴다.
 */
@Component
@RequiredArgsConstructor
public class DailyNotificationRecorder {

  private final NotificationRepository notificationRepository;
  private final FamilyMemberRepository familyMemberRepository;

  @Transactional(propagation = Propagation.MANDATORY)
  public void record(
      CustomUuid familyUuid, NotificationType type, LocalDate processedDate, String message) {
    for (FamilyMember member : familyMemberRepository.findAllActiveByFamilyUuid(familyUuid)) {
      notificationRepository
          .findDaily(familyUuid, member.getUserUuid(), type, processedDate)
          .ifPresentOrElse(
              existing -> notificationRepository.updateMessage(existing.getId(), message),
              () ->
                  notificationRepository.save(
                      Notification.builder()
                          .familyUuid(familyUuid)
                          .userUuid(member.getUserUuid())
                          .type(type)
                          .title(type.getDisplayName())
                          .message(message)
                          .yearMonth(Notification.formatYearMonth(YearMonth.from(processedDate)))
                          .processedDate(processedDate)
                          .build()));
    }
  }
}
