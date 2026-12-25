package com.bifos.accountbook.monthlygoal.application.service;

import com.bifos.accountbook.category.application.dto.CategoryResponse;
import com.bifos.accountbook.category.application.service.CategoryService;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.dashboard.domain.repository.DashboardRepository;
import com.bifos.accountbook.family.application.access.FamilyUuid;
import com.bifos.accountbook.family.application.access.UserUuid;
import com.bifos.accountbook.family.application.access.ValidateFamilyAccess;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.monthlygoal.application.dto.MonthlyGoalItemResponse;
import com.bifos.accountbook.monthlygoal.application.dto.MonthlyGoalProgressItem;
import com.bifos.accountbook.monthlygoal.application.dto.MonthlyGoalProgressResponse;
import com.bifos.accountbook.monthlygoal.application.dto.MonthlyGoalResponse;
import com.bifos.accountbook.monthlygoal.application.dto.ReplaceMonthlyGoalRequest;
import com.bifos.accountbook.monthlygoal.domain.entity.MonthlyGoal;
import com.bifos.accountbook.monthlygoal.domain.entity.MonthlyGoalItem;
import com.bifos.accountbook.monthlygoal.domain.repository.MonthlyGoalRepository;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.utils.BusinessTime;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import com.bifos.accountbook.user.domain.repository.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 가족의 월 목표를 읽고 통째로 바꾼다 (ADR-B30). 권한은 가족 구성원 누구나다. 예산(families.monthly_budget, budgetitem)은 읽지도 쓰지도
 * 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MonthlyGoalService {

  private final MonthlyGoalRepository monthlyGoalRepository;
  private final FamilyRepository familyRepository;
  private final CategoryService categoryService;
  private final UserRepository userRepository;
  private final DashboardRepository dashboardRepository;
  private final Clock clock;

  /** 한 달 목표를 읽는다. 저장한 적이 없으면 버전 0 과 빈 항목이다. */
  @ValidateFamilyAccess
  public MonthlyGoalResponse getMonthlyGoal(
      @UserUuid CustomUuid userUuid, @FamilyUuid CustomUuid familyUuid, YearMonth month) {
    return toResponse(
        userUuid,
        familyUuid,
        month,
        monthlyGoalRepository.findByFamilyUuidAndMonth(familyUuid, month));
  }

  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
  private static final BigDecimal EIGHTY = BigDecimal.valueOf(80);

  /**
   * 한 달 목표 대비 진행을 계산한다. 지난 달도 읽는다. 쓴 금액은 그 달 그 카테고리의 예산 대상 지출 합이고, 카테고리의 예산 제외는 지금 설정으로 본다. 지운
   * 카테고리와 예산 제외로 바뀐 카테고리의 항목은 쓴 금액이 0 이다.
   */
  @ValidateFamilyAccess
  public MonthlyGoalProgressResponse getProgress(
      @UserUuid CustomUuid userUuid, @FamilyUuid CustomUuid familyUuid, YearMonth month) {
    Optional<MonthlyGoal> goal = monthlyGoalRepository.findByFamilyUuidAndMonth(familyUuid, month);
    if (goal.isEmpty()) {
      return MonthlyGoalProgressResponse.builder()
          .month(month.toString())
          .version(0)
          .items(List.of())
          .build();
    }
    Map<String, BigDecimal> spentByCategory =
        dashboardRepository.getMonthlyBudgetExpenseAmountsByCategory(
            familyUuid, month.getYear(), month.getMonthValue());
    Map<CustomUuid, String> names = categoryNames(familyUuid);
    List<MonthlyGoalProgressItem> items =
        monthlyGoalRepository.findItems(goal.get().getUuid()).stream()
            .map(
                item ->
                    progressOf(
                        item,
                        names.get(item.getCategoryUuid()),
                        spentByCategory.getOrDefault(
                            item.getCategoryUuid().getValue(), BigDecimal.ZERO)))
            .toList();
    return MonthlyGoalProgressResponse.builder()
        .month(month.toString())
        .version(goal.get().getVersion())
        .items(items)
        .build();
  }

  private static MonthlyGoalProgressItem progressOf(
      MonthlyGoalItem item, String categoryName, BigDecimal spent) {
    BigDecimal goal = item.getAmount();
    BigDecimal difference = goal.subtract(spent);
    Long percent =
        goal.signum() == 0
            ? null
            : spent.multiply(HUNDRED).divide(goal, 0, RoundingMode.CEILING).longValueExact();
    return MonthlyGoalProgressItem.builder()
        .categoryUuid(item.getCategoryUuid().getValue())
        .categoryName(categoryName)
        .goal(goal)
        .spent(spent)
        .remaining(difference.max(BigDecimal.ZERO))
        .over(difference.negate().max(BigDecimal.ZERO))
        .percent(percent)
        .over80(spent.multiply(HUNDRED).compareTo(goal.multiply(EIGHTY)) > 0)
        .over100(spent.compareTo(goal) > 0)
        .build();
  }

  /**
   * 한 달 목표를 통째로 바꾼다.
   *
   * <p>READ COMMITTED 로 연다. 가족 권한 검사가 트랜잭션 안에서 먼저 읽어, REPEATABLE READ 면 가족 잠금 뒤에도 잠금 전 스냅샷의 목표를 읽기
   * 때문이다. 가족 행을 잠근 뒤 지금 버전을 읽어 expectedVersion 과 비교하고, 카테고리를 DB 에서 확인한다.
   *
   * @throws BusinessException 달이 한국 시간 이번 달도 다음 달도 아니면 MG002, 버전이 다르면 MG001(data 에 지금 목표), 새로 넣거나
   *     값을 고칠 카테고리가 예산 제외면 MG003
   */
  @ValidateFamilyAccess
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public MonthlyGoalResponse replaceMonthlyGoal(
      @UserUuid CustomUuid userUuid,
      @FamilyUuid CustomUuid familyUuid,
      YearMonth month,
      ReplaceMonthlyGoalRequest request) {
    YearMonth current = YearMonth.now(clock.withZone(BusinessTime.ZONE));
    if (!month.equals(current) && !month.equals(current.plusMonths(1))) {
      throw new BusinessException(ErrorCode.MONTHLY_GOAL_MONTH_NOT_EDITABLE)
          .addParameter("month", month.toString());
    }

    familyRepository
        .lockActiveByUuid(familyUuid)
        .orElseThrow(() -> new BusinessException(ErrorCode.FAMILY_NOT_FOUND));

    Optional<MonthlyGoal> existing =
        monthlyGoalRepository.findByFamilyUuidAndMonth(familyUuid, month);
    int currentVersion = existing.map(MonthlyGoal::getVersion).orElse(0);
    if (request.getExpectedVersion() != currentVersion) {
      throw new BusinessException(ErrorCode.MONTHLY_GOAL_VERSION_CONFLICT)
          .withData(toResponse(userUuid, familyUuid, month, existing));
    }

    List<MonthlyGoalItem> existingItems =
        existing.map(goal -> monthlyGoalRepository.findItems(goal.getUuid())).orElse(List.of());
    List<ParsedItem> items = parseAndValidate(familyUuid, request.getItems(), existingItems);

    LocalDateTime now = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MILLIS);
    MonthlyGoal goal;
    if (existing.isPresent()) {
      goal = existing.get();
      goal.confirmAgain(userUuid, now);
      goal = monthlyGoalRepository.save(goal);
      // 지우기가 먼저 DB 에 반영돼야 같은 카테고리를 다시 넣어도 유일 키에 걸리지 않는다
      monthlyGoalRepository.deleteItems(goal.getUuid());
    } else {
      goal = monthlyGoalRepository.save(MonthlyGoal.first(familyUuid, month, userUuid, now));
    }

    CustomUuid goalUuid = goal.getUuid();
    monthlyGoalRepository.saveItems(
        items.stream()
            .map(
                item ->
                    MonthlyGoalItem.builder()
                        .monthlyGoalUuid(goalUuid)
                        .categoryUuid(item.categoryUuid())
                        .amount(item.amount())
                        .reason(item.reason())
                        .build())
            .toList());

    return toResponse(userUuid, familyUuid, month, Optional.of(goal));
  }

  /**
   * 중복을 거절하고, 기존 항목과 카테고리·금액·근거가 모두 같지 않은 항목만 카테고리를 검사한다. 그대로 둔 항목은 지운 카테고리나 예산 제외로 바뀐 카테고리여도 보존한다.
   */
  private List<ParsedItem> parseAndValidate(
      CustomUuid familyUuid,
      List<ReplaceMonthlyGoalRequest.Item> requested,
      List<MonthlyGoalItem> existingItems) {
    Map<CustomUuid, MonthlyGoalItem> existingByCategory = new HashMap<>();
    existingItems.forEach(item -> existingByCategory.put(item.getCategoryUuid(), item));

    // 입력 오류(형식, 중복)를 모두 본 뒤에 카테고리를 검사한다
    Set<CustomUuid> seen = new HashSet<>();
    List<ParsedItem> parsed =
        requested.stream()
            .map(
                raw -> {
                  CustomUuid categoryUuid = parseUuid(raw.getCategoryUuid());
                  if (!seen.add(categoryUuid)) {
                    throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "중복된 카테고리가 있습니다")
                        .addParameter("categoryUuid", categoryUuid.getValue());
                  }
                  return new ParsedItem(categoryUuid, raw.getAmount(), raw.getReason());
                })
            .toList();
    return parsed.stream()
        .map(
            item -> {
              CustomUuid categoryUuid = item.categoryUuid();
              if (!item.sameAs(existingByCategory.get(categoryUuid))) {
                CategoryResponse category =
                    categoryService.validateAndFindAfterFamilyLock(
                        familyUuid, categoryUuid, CategoryType.EXPENSE);
                if (category.isExcludeFromBudget()) {
                  throw new BusinessException(ErrorCode.MONTHLY_GOAL_CATEGORY_EXCLUDED)
                      .addParameter("categoryUuid", categoryUuid.getValue());
                }
              }
              return item;
            })
        .toList();
  }

  private MonthlyGoalResponse toResponse(
      CustomUuid userUuid, CustomUuid familyUuid, YearMonth month, Optional<MonthlyGoal> goal) {
    if (goal.isEmpty()) {
      return MonthlyGoalResponse.builder()
          .month(month.toString())
          .version(0)
          .confirmedByMe(false)
          .items(List.of())
          .build();
    }
    MonthlyGoal value = goal.get();
    Map<CustomUuid, String> names = categoryNames(familyUuid);
    List<MonthlyGoalItemResponse> items =
        monthlyGoalRepository.findItems(value.getUuid()).stream()
            .map(
                item ->
                    MonthlyGoalItemResponse.builder()
                        .categoryUuid(item.getCategoryUuid().getValue())
                        .categoryName(names.get(item.getCategoryUuid()))
                        .amount(item.getAmount())
                        .reason(item.getReason())
                        .build())
            .toList();
    return MonthlyGoalResponse.builder()
        .month(month.toString())
        .version(value.getVersion())
        .confirmedAt(value.getConfirmedAt().atZone(clock.getZone()).toOffsetDateTime())
        .confirmedByName(
            userRepository
                .findByUuid(value.getConfirmedByUserUuid())
                .map(User::getName)
                .orElse(null))
        .confirmedByMe(value.getConfirmedByUserUuid().equals(userUuid))
        .items(items)
        .build();
  }

  /** 가족의 활성 카테고리 이름. 지운 카테고리는 키가 없다. */
  private Map<CustomUuid, String> categoryNames(CustomUuid familyUuid) {
    Map<CustomUuid, String> names = new HashMap<>();
    for (Category category : categoryService.getFamilyCategoriesEntity(familyUuid)) {
      names.put(category.getUuid(), category.getName());
    }
    return names;
  }

  private static CustomUuid parseUuid(String raw) {
    try {
      return CustomUuid.from(raw);
    } catch (IllegalArgumentException e) {
      throw new BusinessException(ErrorCode.INVALID_UUID_FORMAT).addParameter("categoryUuid", raw);
    }
  }

  private record ParsedItem(CustomUuid categoryUuid, BigDecimal amount, String reason) {

    boolean sameAs(MonthlyGoalItem existing) {
      return existing != null
          && existing.getAmount().compareTo(amount) == 0
          && existing.getReason().equals(reason);
    }
  }
}
