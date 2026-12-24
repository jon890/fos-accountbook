package com.bifos.accountbook.notification.application.service;

import com.bifos.accountbook.notification.domain.value.NotificationType;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.LocalDate;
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

  private final DailyNotificationRecorder dailyNotificationRecorder;

  @Transactional(propagation = Propagation.MANDATORY)
  public void recordDailyCount(CustomUuid familyUuid, LocalDate processedDate, long count) {
    dailyNotificationRecorder.record(
        familyUuid,
        NotificationType.RECURRING_INCOME_CREATED,
        processedDate,
        String.format("오늘 반복 수입 %d건이 자동으로 기록되었습니다.", count));
  }
}
