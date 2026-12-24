package com.bifos.accountbook.recurring.application.service;

import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.notification.application.service.DailyNotificationRecorder;
import com.bifos.accountbook.notification.domain.value.NotificationType;
import com.bifos.accountbook.recurring.domain.entity.RecurringExpense;
import com.bifos.accountbook.recurring.domain.repository.RecurringExpenseRepository;
import com.bifos.accountbook.recurring.domain.repository.RecurringExpenseRepository.RecordedMonth;
import com.bifos.accountbook.shared.utils.BusinessTime;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 가족 하나의 고정비 납부 예정 알림을 한 트랜잭션에서 보낸다(ADR-B08). 보낸 표시와 알림이 함께 저장되거나 함께 취소되어, 실패하면 다음 실행에서 다시 보낸다.
 *
 * <p>첫 문장에서 가족 행을 잠그고, 잠그기 전에는 설정과 지출을 읽지 않는다. 이유는 {@link RecurringExpenseGenerator} 와 같다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecurringExpenseDueNotifier {

  private final RecurringExpenseRepository recurringExpenseRepository;
  private final DailyNotificationRecorder dailyNotificationRecorder;
  private final FamilyRepository familyRepository;
  private final Clock clock;

  /** 새로 알릴 예정 건이 있으면 오늘 알린 건을 모두 담아 구성원마다 알림을 만들거나 고치고 true 를 돌려준다. */
  @Transactional
  public boolean notifyFamily(CustomUuid familyUuid) {
    if (familyRepository.lockActiveByUuid(familyUuid).isEmpty()) {
      return false;
    }
    // 잠금을 얻은 뒤 날짜를 구한다. 실행이 자정을 넘기면 이후 가족은 새 날짜로 판단한다
    LocalDate today = LocalDate.now(clock.withZone(BusinessTime.ZONE));
    List<YearMonth> months = RecurringExpense.dueNoticeMonths(today);
    List<RecurringExpense> settings =
        recurringExpenseRepository.findAllActiveByFamilyUuid(familyUuid.getValue());
    Set<RecordedMonth> recorded =
        recurringExpenseRepository.findRecordedMonths(
            settings.stream().map(RecurringExpense::getUuid).toList(), months);

    int added = 0;
    for (RecurringExpense setting : settings) {
      for (YearMonth month : months) {
        if (setting.needsDueNotice(month, today)
            && !recorded.contains(new RecordedMonth(setting.getUuid(), month))) {
          setting.markDueNotified(month, today);
          added++;
        }
      }
    }
    if (added == 0) {
      return false;
    }

    // 저장소가 만든 순서로 주고 정렬은 순서를 지키므로, 예정일이 같으면 만든 순서다
    List<DueItem> items =
        settings.stream()
            .filter(setting -> today.equals(setting.getDueNotifiedOn()))
            .filter(
                setting ->
                    !recorded.contains(
                        new RecordedMonth(setting.getUuid(), notifiedMonth(setting))))
            .map(
                setting ->
                    new DueItem(
                        setting.getName(), setting.schedule().dueDateIn(notifiedMonth(setting))))
            .sorted(Comparator.comparing(DueItem::dueDate))
            .toList();
    dailyNotificationRecorder.record(
        familyUuid, NotificationType.RECURRING_EXPENSE_DUE, today, message(items));

    // 이름과 금액은 남기지 않는다
    log.info(
        "Recurring expense due notice recorded: familyUuid={}, added={}, total={}",
        familyUuid.getValue(),
        added,
        items.size());
    return true;
  }

  private static YearMonth notifiedMonth(RecurringExpense setting) {
    return YearMonth.parse(setting.getDueNotifiedMonth());
  }

  private static String message(List<DueItem> items) {
    return items.stream()
        .map(DueItem::describe)
        .collect(
            Collectors.joining(", ", RecurringExpense.NOTICE_LEAD_DAYS + "일 안에 낼 고정비가 있어요: ", ""));
  }

  private record DueItem(String name, LocalDate dueDate) {

    String describe() {
      return "%s(%d월 %d일)".formatted(name, dueDate.getMonthValue(), dueDate.getDayOfMonth());
    }
  }
}
