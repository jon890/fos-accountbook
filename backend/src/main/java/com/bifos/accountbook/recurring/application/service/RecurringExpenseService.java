package com.bifos.accountbook.recurring.application.service;

import com.bifos.accountbook.category.application.dto.CategoryInfo;
import com.bifos.accountbook.category.application.service.CategoryService;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.expense.application.dto.ExpenseResponse;
import com.bifos.accountbook.family.application.access.FamilyUuid;
import com.bifos.accountbook.family.application.access.FamilyValidationService;
import com.bifos.accountbook.family.application.access.UserUuid;
import com.bifos.accountbook.family.application.access.ValidateFamilyAccess;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.recurring.application.dto.RecurringExpenseDto;
import com.bifos.accountbook.recurring.application.dto.UpcomingRecurringExpense;
import com.bifos.accountbook.recurring.domain.entity.RecurringExpense;
import com.bifos.accountbook.recurring.domain.repository.RecurringExpenseRepository;
import com.bifos.accountbook.recurring.domain.repository.RecurringExpenseRepository.RecordedMonth;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseSchedule;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.utils.BusinessTime;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RecurringExpenseService {

  private final RecurringExpenseRepository recurringExpenseRepository;
  private final RecurringExpenseRecorder recorder;
  private final CategoryRepository categoryRepository;
  private final CategoryService categoryService;
  private final FamilyRepository familyRepository;
  private final FamilyValidationService familyValidationService;
  private final Clock clock;

  @Transactional
  public RecurringExpenseDto.Response create(
      CustomUuid userUuid, CustomUuid familyUuid, RecurringExpenseDto.Create dto) {

    lockFamilyForMember(userUuid, familyUuid);
    RecurringExpenseSchedule schedule =
        RecurringExpenseSchedule.create(
            dto.getDayOfMonth(), dto.getLastDay(), dto.getPayMonths(), dto.getRecordMode());
    CategoryInfo category = validateCategory(familyUuid, dto.getCategoryUuid());

    LocalDate today = today();
    RecurringExpense entity =
        recurringExpenseRepository.save(
            RecurringExpense.register(
                familyUuid,
                dto.getCategoryUuid(),
                userUuid,
                dto.getName(),
                dto.getAmount(),
                schedule,
                today.plusDays(1)));

    return toResponse(entity, YearMonth.from(today), today, false, category);
  }

  /**
   * 조회한 달의 합계와 설정 목록, 오늘 기준의 확인 대기를 함께 준다.
   *
   * @param month 조회할 달. null 이면 한국 시간 이번 달이다
   */
  @ValidateFamilyAccess
  public RecurringExpenseDto.Overview getOverview(
      @UserUuid CustomUuid userUuid, @FamilyUuid CustomUuid familyUuid, YearMonth month) {

    LocalDate today = today();
    YearMonth target = month != null ? month : YearMonth.from(today);
    List<YearMonth> confirmableMonths = RecurringExpense.confirmableMonths(today);
    List<RecurringExpense> entities =
        recurringExpenseRepository.findAllActiveByFamilyUuid(familyUuid.getValue());
    Map<String, CategoryInfo> categories = categoryMap(familyUuid);

    Set<YearMonth> months = new HashSet<>(confirmableMonths);
    months.add(target);
    Set<RecordedMonth> recorded =
        recurringExpenseRepository.findRecordedMonths(
            entities.stream().map(RecurringExpense::getUuid).toList(), months);

    // 저장소가 만든 순서로 주고 정렬은 순서를 지키므로, 납부일이 같으면 만든 순서다
    List<RecurringExpenseDto.Response> items =
        entities.stream()
            .sorted(Comparator.comparingInt(entity -> entity.schedule().displayDay()))
            .map(
                entity ->
                    toResponse(
                        entity,
                        target,
                        today,
                        recorded.contains(new RecordedMonth(entity.getUuid(), target)),
                        categories.get(entity.getCategoryUuid())))
            .toList();

    List<RecurringExpenseDto.PendingConfirmation> pendingConfirmations =
        entities.stream()
            .flatMap(
                entity ->
                    confirmableMonths.stream()
                        .filter(candidate -> entity.awaitsConfirmation(candidate, today))
                        .filter(
                            candidate ->
                                !recorded.contains(new RecordedMonth(entity.getUuid(), candidate)))
                        .map(
                            candidate ->
                                RecurringExpenseDto.PendingConfirmation.of(
                                    entity, categories.get(entity.getCategoryUuid()), candidate)))
            .sorted(Comparator.comparing(RecurringExpenseDto.PendingConfirmation::dueDate))
            .toList();

    return new RecurringExpenseDto.Overview(
        sumPaidIn(entities, target), items, pendingConfirmations);
  }

  /**
   * 그 달에 내는 활성 설정의 설정 금액 합계. 확인하며 고친 금액과 환급은 반영하지 않는다.
   *
   * @param month 조회할 달. null 이면 한국 시간 이번 달이다
   */
  @ValidateFamilyAccess
  public BigDecimal getMonthlyTotal(
      @UserUuid CustomUuid userUuid, @FamilyUuid CustomUuid familyUuid, YearMonth month) {

    return sumPaidIn(
        recurringExpenseRepository.findAllActiveByFamilyUuid(familyUuid.getValue()),
        month != null ? month : YearMonth.from(today()));
  }

  /**
   * 앞으로 지출이 될 예정 건. 이번 달과 다음 달에 자동으로 기록할 것(이번 달에 놓쳐 보충할 것 포함)과 확인 대기를 준다. 카드 거래 가져오기가 같은 결제를 두 번 넣지
   * 않으려고 본다. 권한은 부르는 쪽이 먼저 확인한다.
   */
  public List<UpcomingRecurringExpense> findUpcoming(CustomUuid familyUuid) {
    LocalDate today = today();
    YearMonth current = YearMonth.from(today);
    List<YearMonth> months = RecurringExpense.confirmableMonths(today);
    List<RecurringExpense> entities =
        recurringExpenseRepository.findAllActiveByFamilyUuid(familyUuid.getValue());
    Set<RecordedMonth> recorded =
        recurringExpenseRepository.findRecordedMonths(
            entities.stream().map(RecurringExpense::getUuid).toList(), months);

    List<UpcomingRecurringExpense> upcoming = new ArrayList<>();
    for (RecurringExpense entity : entities) {
      for (YearMonth month : months) {
        if (recorded.contains(new RecordedMonth(entity.getUuid(), month))) {
          continue;
        }
        boolean awaiting = entity.awaitsConfirmation(month, today);
        LocalDate dueDate =
            awaiting
                ? entity.schedule().dueDateIn(month)
                : month.isBefore(current) ? null : entity.upcomingAutoRecordDate(month, today);
        if (dueDate != null) {
          upcoming.add(
              new UpcomingRecurringExpense(
                  entity.getName(), dueDate, entity.getAmount(), awaiting));
        }
      }
    }
    return upcoming;
  }

  @Transactional
  public RecurringExpenseDto.Response update(
      CustomUuid userUuid, CustomUuid familyUuid, CustomUuid uuid, RecurringExpenseDto.Update dto) {

    lockFamilyForMember(userUuid, familyUuid);
    RecurringExpense entity = findActiveOwnedBy(familyUuid, uuid);

    RecurringExpenseSchedule schedule =
        entity
            .schedule()
            .change(dto.getDayOfMonth(), dto.getLastDay(), dto.getPayMonths(), dto.getRecordMode());
    if (dto.getCategoryUuid() != null) {
      validateCategory(familyUuid, dto.getCategoryUuid());
    }

    LocalDate today = today();
    entity.update(
        dto.getCategoryUuid(), dto.getName(), dto.getAmount(), schedule, today.plusDays(1));

    YearMonth currentMonth = YearMonth.from(today);
    boolean recorded =
        recurringExpenseRepository.existsByRecurringExpenseUuidAndYearMonth(
            entity.getUuid().getValue(), currentMonth.toString());
    return toResponse(
        entity,
        currentMonth,
        today,
        recorded,
        categoryMap(familyUuid).get(entity.getCategoryUuid()));
  }

  /**
   * 확인 대기를 고정지출로 기록한다. 작성자는 확인한 사람이고 설정 금액은 바꾸지 않는다. 예산에서 빠지는 지출이라 예산 알림 이벤트를 내지 않는다.
   *
   * @throws BusinessException 활성 설정이 없거나 다른 가족의 설정이면 RECURRING_EXPENSE_NOT_FOUND, 기록한 달이면
   *     RECURRING_EXPENSE_ALREADY_RECORDED, 확인 대기가 아니면 RECURRING_EXPENSE_NOT_CONFIRMABLE, 날짜가 범위를
   *     벗어나면 INVALID_EXPENSE_DATE
   */
  @Transactional
  public ExpenseResponse confirm(
      CustomUuid userUuid,
      CustomUuid familyUuid,
      CustomUuid uuid,
      RecurringExpenseDto.Confirm dto) {

    final Family family = lockFamilyForMember(userUuid, familyUuid);
    RecurringExpense entity =
        recurringExpenseRepository
            .findActiveByFamilyUuidAndUuid(familyUuid, uuid)
            .orElseThrow(() -> notFound(uuid));

    YearMonth month = dto.month();
    if (recurringExpenseRepository.existsByRecurringExpenseUuidAndYearMonth(
        uuid.getValue(), month.toString())) {
      throw new BusinessException(ErrorCode.RECURRING_EXPENSE_ALREADY_RECORDED);
    }
    LocalDate today = today();
    if (!entity.awaitsConfirmation(month, today)) {
      throw new BusinessException(ErrorCode.RECURRING_EXPENSE_NOT_CONFIRMABLE);
    }

    LocalDate dueDate = entity.schedule().dueDateIn(month);
    LocalDate date = dto.date() != null ? dto.date() : dueDate;
    LocalDate latest = dueDate.isAfter(today) ? dueDate : today;
    if (date.isBefore(month.minusMonths(1).atDay(1)) || date.isAfter(latest)) {
      throw new BusinessException(
          ErrorCode.INVALID_EXPENSE_DATE, "예정한 달의 전달 1일부터 오늘과 예정일 가운데 늦은 날까지 고를 수 있습니다");
    }

    CategoryInfo category = validateCategory(familyUuid, entity.getCategoryUuid());
    // 확인으로 만든 지출에는 결제수단이 없다
    return ExpenseResponse.from(
        recorder.record(family, entity, month, userUuid, dto.amount(), date), category, null);
  }

  @Transactional
  public void delete(CustomUuid userUuid, CustomUuid familyUuid, CustomUuid uuid) {

    lockFamilyForMember(userUuid, familyUuid);
    findActiveOwnedBy(familyUuid, uuid).end();
  }

  @Transactional
  public void moveRecurringExpensesToDefaultCategory(
      CustomUuid familyUuid, CustomUuid oldCategoryUuid) {
    Category defaultCategory =
        categoryRepository
            .getDefaultCategoryByFamily(familyUuid, CategoryType.EXPENSE)
            .orElseThrow(() -> new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));

    recurringExpenseRepository.moveRecurringExpenses(oldCategoryUuid, defaultCategory.getUuid());
  }

  /**
   * 카테고리 삭제와 줄을 서도록 가족을 잠그고 권한을 확인한다. 잠금이 트랜잭션의 첫 조회여야 해서 권한을 먼저 조회하는 {@link ValidateFamilyAccess}
   * 를 쓰지 않는다.
   */
  private Family lockFamilyForMember(CustomUuid userUuid, CustomUuid familyUuid) {
    var family = familyRepository.lockActiveByUuid(familyUuid);
    familyValidationService.validateFamilyAccess(userUuid, familyUuid);
    return family.orElseThrow(() -> new BusinessException(ErrorCode.FAMILY_NOT_FOUND));
  }

  private RecurringExpense findActiveOwnedBy(CustomUuid familyUuid, CustomUuid uuid) {
    RecurringExpense entity =
        recurringExpenseRepository.findActiveByUuid(uuid).orElseThrow(() -> notFound(uuid));
    if (!entity.getFamilyUuid().equals(familyUuid.getValue())) {
      throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }
    return entity;
  }

  private static BusinessException notFound(CustomUuid uuid) {
    return new BusinessException(ErrorCode.RECURRING_EXPENSE_NOT_FOUND)
        .addParameter("uuid", uuid.getValue());
  }

  private CategoryInfo validateCategory(CustomUuid familyUuid, String categoryUuid) {
    return categoryService
        .validateAndFindAfterFamilyLock(
            familyUuid, CustomUuid.from(categoryUuid), CategoryType.EXPENSE)
        .toCategoryInfo();
  }

  private Map<String, CategoryInfo> categoryMap(CustomUuid familyUuid) {
    return categoryService.getFamilyCategoriesEntity(familyUuid).stream()
        .collect(Collectors.toMap(c -> c.getUuid().getValue(), CategoryInfo::from));
  }

  private static BigDecimal sumPaidIn(List<RecurringExpense> entities, YearMonth month) {
    return entities.stream()
        .filter(entity -> entity.schedule().isPaidIn(month))
        .map(RecurringExpense::getAmount)
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  private RecurringExpenseDto.Response toResponse(
      RecurringExpense entity,
      YearMonth month,
      LocalDate today,
      boolean recorded,
      CategoryInfo category) {
    // 만든 시각은 JVM 기본 시간대로 저장한다 (ADR-B21)
    LocalDate createdOn =
        entity
            .getCreatedAt()
            .atZone(clock.getZone())
            .withZoneSameInstant(BusinessTime.ZONE)
            .toLocalDate();
    return RecurringExpenseDto.Response.from(
        entity, month, recorded, entity.statusIn(month, today, recorded, createdOn), category);
  }

  private LocalDate today() {
    return LocalDate.now(clock.withZone(BusinessTime.ZONE));
  }
}
