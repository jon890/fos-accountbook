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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 반복 수입 자동 기록의 일별 앱 알림(ADR-B29). 수입·처리 이력을 저장하는 트랜잭션 안에서 불러 같은 커밋에 남긴다. 활성 구성원마다 실제 처리일의 알림 한 행을
 * 두고, 같은 날 추가 성공은 메시지의 건수만 갱신한다. 메시지에는 수입 이름과 금액을 넣지 않는다.
 */
@Service
@RequiredArgsConstructor
public class RecurringIncomeNotificationService {

  static final NotificationType TYPE = NotificationType.RECURRING_INCOME_CREATED;

  private final NotificationRepository notificationRepository;
  private final FamilyMemberRepository familyMemberRepository;

  @Transactional(propagation = Propagation.MANDATORY)
  public void recordDailyCount(CustomUuid familyUuid, LocalDate processedDate, long count) {
    String message = String.format("오늘 반복 수입 %d건이 자동으로 기록되었습니다.", count);
    for (FamilyMember member : familyMemberRepository.findAllActiveByFamilyUuid(familyUuid)) {
      notificationRepository
          .findDaily(familyUuid, member.getUserUuid(), TYPE, processedDate)
          .ifPresentOrElse(
              existing -> notificationRepository.updateMessage(existing.getId(), message),
              () ->
                  notificationRepository.save(
                      Notification.builder()
                          .familyUuid(familyUuid)
                          .userUuid(member.getUserUuid())
                          .type(TYPE)
                          .title(TYPE.getDisplayName())
                          .message(message)
                          .yearMonth(Notification.formatYearMonth(YearMonth.from(processedDate)))
                          .processedDate(processedDate)
                          .build()));
    }
  }
}
