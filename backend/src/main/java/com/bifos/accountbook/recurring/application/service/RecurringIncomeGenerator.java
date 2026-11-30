package com.bifos.accountbook.recurring.application.service;

import com.bifos.accountbook.category.application.service.CategoryService;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.income.application.service.IncomeService;
import com.bifos.accountbook.notification.application.service.RecurringIncomeNotificationService;
import com.bifos.accountbook.recurring.domain.entity.RecurringIncome;
import com.bifos.accountbook.recurring.domain.entity.RecurringIncomeRun;
import com.bifos.accountbook.recurring.domain.repository.RecurringIncomeRepository;
import com.bifos.accountbook.recurring.domain.repository.RecurringIncomeRunRepository;
import com.bifos.accountbook.recurring.domain.value.RecurringIncomeSchedule;
import com.bifos.accountbook.shared.utils.BusinessTime;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 반복 수입 설정 하나를 한 트랜잭션에서 처리한다(ADR-B28, ADR-B29). 첫 문장에서 가족 행을 잠그고, 잠금 전에는 설정을 읽지 않는다. 잠금 전에 읽으면 영속성
 * 컨텍스트와 DB 스냅샷에 옛 값이 남아 직전의 수정·종료·카테고리 이관을 놓친다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecurringIncomeGenerator {

  private final FamilyRepository familyRepository;
  private final RecurringIncomeRepository recurringIncomeRepository;
  private final RecurringIncomeRunRepository recurringIncomeRunRepository;
  private final CategoryService categoryService;
  private final IncomeService incomeService;
  private final RecurringIncomeNotificationService notificationService;
  private final Clock clock;

  /** 이번 달 예정일이 지났고 아직 처리하지 않은 설정이면 예정일로 수입을 기록하고 true 를 돌려준다. */
  @Transactional
  public boolean generate(CustomUuid familyUuid, CustomUuid uuid) {
    Optional<Family> family = familyRepository.lockActiveByUuid(familyUuid);
    if (family.isEmpty()) {
      return false;
    }
    Optional<RecurringIncome> found =
        recurringIncomeRepository.findActiveByFamilyUuidAndUuid(familyUuid, uuid);
    if (found.isEmpty()) {
      return false;
    }
    RecurringIncome setting = found.get();

    // 잠금을 얻은 뒤 날짜를 구한다. 실행이 자정을 넘기면 이후 건은 새 날짜와 월로 판단한다.
    LocalDate today = LocalDate.now(clock.withZone(BusinessTime.ZONE));
    YearMonth month = YearMonth.from(today);
    LocalDate scheduled =
        RecurringIncomeSchedule.fromStoredDay(setting.getDayOfMonth()).dateIn(month);
    if (scheduled.isBefore(setting.getEffectiveFrom())
        || scheduled.isAfter(today)
        || recurringIncomeRunRepository.existsByRecurringIncomeUuidAndYearMonth(uuid, month)) {
      return false;
    }

    categoryService.validateActiveCategory(
        familyUuid, setting.getCategoryUuid(), CategoryType.INCOME);
    incomeService.createRecurringIncome(
        family.get(),
        setting.getCategoryUuid(),
        setting.getUserUuid(),
        setting.getAmount(),
        setting.getName(),
        scheduled.atStartOfDay());
    recurringIncomeRunRepository.save(new RecurringIncomeRun(setting, month, today));
    long todayCount =
        recurringIncomeRunRepository.countByFamilyUuidAndProcessedDate(familyUuid, today);
    notificationService.recordDailyCount(familyUuid, today, todayCount);

    log.info(
        "Recurring income recorded: recurringIncomeUuid={}, yearMonth={}", uuid.getValue(), month);
    return true;
  }
}
