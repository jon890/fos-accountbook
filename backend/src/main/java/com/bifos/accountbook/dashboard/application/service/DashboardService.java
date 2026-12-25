package com.bifos.accountbook.dashboard.application.service;

import com.bifos.accountbook.budgetitem.domain.repository.BudgetItemRepository;
import com.bifos.accountbook.dashboard.application.dto.BudgetSummaryAmount;
import com.bifos.accountbook.dashboard.application.dto.BudgetSummaryItem;
import com.bifos.accountbook.dashboard.application.dto.BudgetSummaryResponse;
import com.bifos.accountbook.dashboard.application.dto.BudgetTotalAsOfResponse;
import com.bifos.accountbook.dashboard.application.dto.CategoryBreakdownItem;
import com.bifos.accountbook.dashboard.application.dto.CategoryBreakdownResponse;
import com.bifos.accountbook.dashboard.application.dto.DailyStat;
import com.bifos.accountbook.dashboard.application.dto.DailyStatsResponse;
import com.bifos.accountbook.dashboard.application.dto.MemberAmount;
import com.bifos.accountbook.dashboard.application.dto.MonthlyStatsResponse;
import com.bifos.accountbook.dashboard.application.dto.MonthlyTrendPoint;
import com.bifos.accountbook.dashboard.application.dto.MonthlyTrendResponse;
import com.bifos.accountbook.dashboard.domain.repository.DashboardRepository;
import com.bifos.accountbook.dashboard.domain.repository.projection.BudgetTotalAsOfProjection;
import com.bifos.accountbook.dashboard.domain.repository.projection.MonthlyTrendProjection;
import com.bifos.accountbook.expense.application.dto.CategoryExpenseStat;
import com.bifos.accountbook.expense.application.dto.CategoryExpenseSummaryResponse;
import com.bifos.accountbook.expense.application.dto.ExpenseSummarySearchRequest;
import com.bifos.accountbook.expense.domain.repository.ExpenseHistoryGuaranteeRepository;
import com.bifos.accountbook.expense.domain.repository.projection.CategoryExpenseProjection;
import com.bifos.accountbook.family.application.access.FamilyUuid;
import com.bifos.accountbook.family.application.access.UserUuid;
import com.bifos.accountbook.family.application.access.ValidateFamilyAccess;
import com.bifos.accountbook.family.application.service.ExpenseHistoryClock;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.utils.BusinessTime;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 대시보드 서비스 - 대시보드 통계 데이터 조회 - 지출/수입 요약 통계 - 카테고리별 집계 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DashboardService {

  private final DashboardRepository dashboardRepository;
  private final FamilyRepository familyRepository;
  private final BudgetItemRepository budgetItemRepository;
  private final ExpenseHistoryGuaranteeRepository expenseHistoryGuaranteeRepository;
  private final ExpenseHistoryClock expenseHistoryClock;
  private final Clock clock;

  /**
   * 카테고리별 지출 요약 조회 - 전체 지출 합계 - 카테고리별 지출 통계 (금액, 건수, 비율)
   *
   * @param userUuid 사용자 UUID
   * @param familyUuid 가족 UUID
   * @param searchRequest 검색 조건 (날짜, 카테고리)
   * @return 카테고리별 지출 요약
   */
  @ValidateFamilyAccess
  public CategoryExpenseSummaryResponse getCategoryExpenseSummary(
      @UserUuid CustomUuid userUuid,
      @FamilyUuid CustomUuid familyUuid,
      ExpenseSummarySearchRequest searchRequest) {

    // 카테고리 UUID 변환 (null 가능)
    CustomUuid categoryCustomUuid =
        searchRequest.getCategoryUuid() != null
            ? CustomUuid.from(searchRequest.getCategoryUuid())
            : null;

    // 전체 지출 합계 조회
    BigDecimal totalExpense =
        dashboardRepository.getTotalExpenseAmount(
            familyUuid,
            categoryCustomUuid,
            searchRequest.getStartDate(),
            searchRequest.getEndDate());

    // 카테고리별 지출 통계 조회
    List<CategoryExpenseProjection> projections =
        dashboardRepository.getCategoryExpenseStats(
            familyUuid,
            categoryCustomUuid,
            searchRequest.getStartDate(),
            searchRequest.getEndDate());

    // DTO 변환 및 비율 계산
    List<CategoryExpenseStat> categoryStats = convertToStats(projections, totalExpense);

    return CategoryExpenseSummaryResponse.builder()
        .totalExpense(totalExpense)
        .categoryStats(categoryStats)
        .build();
  }

  /** Projection을 DTO로 변환하고 비율 계산 */
  private List<CategoryExpenseStat> convertToStats(
      List<CategoryExpenseProjection> projections, BigDecimal totalExpense) {

    List<CategoryExpenseStat> categoryStats = new ArrayList<>();

    for (CategoryExpenseProjection projection : projections) {
      // 비율 계산 (소수점 2자리)
      Double percentage = calculatePercentage(projection.totalAmount(), totalExpense);

      CategoryExpenseStat stat =
          CategoryExpenseStat.builder()
              .categoryUuid(projection.categoryUuid())
              .categoryName(projection.categoryName())
              .categoryIcon(projection.categoryIcon())
              .categoryColor(projection.categoryColor())
              .totalAmount(projection.totalAmount())
              .count(projection.count())
              .percentage(percentage)
              .build();

      categoryStats.add(stat);
    }

    return categoryStats;
  }

  /** 비율 계산 (소수점 2자리) */
  private Double calculatePercentage(BigDecimal amount, BigDecimal total) {
    if (total.compareTo(BigDecimal.ZERO) <= 0) {
      return 0.0;
    }

    return amount
        .multiply(BigDecimal.valueOf(100))
        .divide(total, 2, RoundingMode.HALF_UP)
        .doubleValue();
  }

  /**
   * 월별 통계 조회 (QueryDSL 기반) - 이번 달 지출/수입 합계를 백엔드에서 직접 집계 - 프론트에서 1000개 가져와서 필터링하던 비효율 개선
   *
   * @param userUuid 사용자 UUID
   * @param familyUuid 가족 UUID
   * @param year 연도 (예: 2025)
   * @param month 월 (1~12)
   * @return 월별 통계 (지출, 수입, 예산, 가족 구성원 수)
   */
  @ValidateFamilyAccess
  public MonthlyStatsResponse getMonthlyStats(
      @UserUuid CustomUuid userUuid, @FamilyUuid CustomUuid familyUuid, int year, int month) {
    // 가족 정보 조회 (구성원 수)
    Family family =
        familyRepository
            .findByUuid(familyUuid)
            .orElseThrow(() -> new BusinessException(ErrorCode.FAMILY_NOT_FOUND));

    // QueryDSL로 월별 지출 합계 조회 (DB에서 직접 집계)
    BigDecimal monthlyExpense =
        dashboardRepository.getMonthlyExpenseAmount(familyUuid, year, month);

    // QueryDSL로 월별 수입 합계 조회 (DB에서 직접 집계)
    BigDecimal monthlyIncome = dashboardRepository.getMonthlyIncomeAmount(familyUuid, year, month);

    // 가족의 월 예산 조회
    BigDecimal budget =
        family.getMonthlyBudget() != null ? family.getMonthlyBudget() : BigDecimal.ZERO;

    // 남은 예산 계산 (예산 - 지출)
    BigDecimal remainingBudget = budget.subtract(monthlyExpense);

    return MonthlyStatsResponse.builder()
        .monthlyExpense(monthlyExpense)
        .monthlyIncome(monthlyIncome)
        .remainingBudget(remainingBudget)
        .familyMembers(family.getMembers() != null ? family.getMembers().size() : 0)
        .budget(budget)
        .year(year)
        .month(month)
        .build();
  }

  /**
   * 예산, 생활비, 예산 항목별 쓴 금액과 한도를 준다. 생활비 한도는 월 예산에서 항목 한도 합을 뺀 값이다. 항목 순서는 만든 순서다
   * (backend/docs/features/budget/design.md).
   */
  @ValidateFamilyAccess
  public BudgetSummaryResponse getBudgetSummary(
      @UserUuid CustomUuid userUuid, @FamilyUuid CustomUuid familyUuid, int year, int month) {
    Family family =
        familyRepository
            .findByUuid(familyUuid)
            .orElseThrow(() -> new BusinessException(ErrorCode.FAMILY_NOT_FOUND));

    BigDecimal totalLimit =
        family.getMonthlyBudget() != null ? family.getMonthlyBudget() : BigDecimal.ZERO;
    BigDecimal totalSpent = dashboardRepository.getMonthlyExpenseAmount(familyUuid, year, month);
    BigDecimal livingSpent =
        dashboardRepository.getMonthlyLivingExpenseAmount(familyUuid, year, month);

    Map<String, BigDecimal> spentByItem =
        dashboardRepository.getMonthlyExpenseAmountsByBudgetItem(familyUuid, year, month);
    List<BudgetSummaryItem> items =
        budgetItemRepository.findAllActiveByFamilyUuid(familyUuid).stream()
            .map(
                item ->
                    BudgetSummaryItem.builder()
                        .budgetItemUuid(item.getUuid().getValue())
                        .name(item.getName())
                        .limit(item.getMonthlyLimit())
                        .spent(spentByItem.getOrDefault(item.getUuid().getValue(), BigDecimal.ZERO))
                        .build())
            .toList();

    BigDecimal itemLimitSum =
        items.stream().map(BudgetSummaryItem::getLimit).reduce(BigDecimal.ZERO, BigDecimal::add);
    BigDecimal livingLimit = totalLimit.subtract(itemLimitSum).max(BigDecimal.ZERO);
    boolean allocationExceeded = totalLimit.signum() > 0 && itemLimitSum.compareTo(totalLimit) > 0;

    return BudgetSummaryResponse.builder()
        .year(year)
        .month(month)
        .total(BudgetSummaryAmount.builder().spent(totalSpent).limit(totalLimit).build())
        .living(BudgetSummaryAmount.builder().spent(livingSpent).limit(livingLimit).build())
        .allocationExceeded(allocationExceeded)
        .items(items)
        .build();
  }

  @ValidateFamilyAccess
  public CategoryBreakdownResponse getCategoryBreakdown(
      @UserUuid CustomUuid userUuid,
      @FamilyUuid CustomUuid familyUuid,
      int year,
      int month,
      boolean compareWithPrev) {
    YearMonth yearMonth = YearMonth.of(year, month);
    LocalDateTime startOfMonth = yearMonth.atDay(1).atStartOfDay();
    LocalDateTime startOfNextMonth = yearMonth.plusMonths(1).atDay(1).atStartOfDay();

    List<CategoryExpenseProjection> currentProjections =
        dashboardRepository.getCategoryExpenseStatsBefore(
            familyUuid, null, startOfMonth, startOfNextMonth);

    BigDecimal totalExpense =
        currentProjections.stream()
            .map(CategoryExpenseProjection::totalAmount)
            .reduce(BigDecimal.ZERO, BigDecimal::add);

    Map<String, BigDecimal> prevAmountByCategory = new HashMap<>();
    if (compareWithPrev) {
      YearMonth prevYearMonth = yearMonth.minusMonths(1);
      LocalDateTime prevStart = prevYearMonth.atDay(1).atStartOfDay();
      LocalDateTime prevStartOfNext = yearMonth.atDay(1).atStartOfDay();

      List<CategoryExpenseProjection> prevProjections =
          dashboardRepository.getCategoryExpenseStatsBefore(
              familyUuid, null, prevStart, prevStartOfNext);

      for (CategoryExpenseProjection p : prevProjections) {
        prevAmountByCategory.put(p.categoryUuid(), p.totalAmount());
      }
    }

    List<CategoryBreakdownItem> items =
        currentProjections.stream()
            .map(
                p -> {
                  Double percentage = calculatePercentage(p.totalAmount(), totalExpense);
                  Double delta = null;
                  BigDecimal previousAmount = null;
                  if (compareWithPrev) {
                    BigDecimal prevAmount = prevAmountByCategory.get(p.categoryUuid());
                    // 직전 달에 지출이 없으면 0 을 준다. deltaPercent 의 null 만으로는
                    // 「비교 안 함」 과 「이번 달 새로 생김」 을 구분할 수 없다 (#362).
                    previousAmount = prevAmount != null ? prevAmount : BigDecimal.ZERO;
                    if (prevAmount != null && prevAmount.compareTo(BigDecimal.ZERO) != 0) {
                      delta =
                          p.totalAmount()
                              .subtract(prevAmount)
                              .multiply(BigDecimal.valueOf(100))
                              .divide(prevAmount, 2, RoundingMode.HALF_UP)
                              .doubleValue();
                    }
                  }
                  return CategoryBreakdownItem.builder()
                      .categoryUuid(p.categoryUuid())
                      .name(p.categoryName())
                      .icon(p.categoryIcon())
                      .color(p.categoryColor())
                      .totalAmount(p.totalAmount())
                      .percentage(percentage)
                      .deltaPercent(delta)
                      .previousAmount(previousAmount)
                      .build();
                })
            .toList();

    return CategoryBreakdownResponse.builder()
        .year(year)
        .month(month)
        .totalExpense(totalExpense)
        .items(items)
        .build();
  }

  @ValidateFamilyAccess
  public MonthlyTrendResponse getMonthlyTrend(
      @UserUuid CustomUuid userUuid,
      @FamilyUuid CustomUuid familyUuid,
      YearMonth fromYearMonth,
      YearMonth toYearMonth) {
    LocalDateTime from = fromYearMonth.atDay(1).atStartOfDay();
    LocalDateTime to = toYearMonth.plusMonths(1).atDay(1).atStartOfDay();

    List<MonthlyTrendProjection> projections =
        dashboardRepository.getMonthlyExpenseTrend(familyUuid, from, to);

    List<MonthlyTrendPoint> points =
        projections.stream()
            .map(
                p ->
                    MonthlyTrendPoint.builder()
                        .year(p.year())
                        .month(p.month())
                        .totalExpense(p.totalExpense())
                        .build())
            .toList();

    BigDecimal average =
        points.isEmpty()
            ? BigDecimal.ZERO
            : points.stream()
                .map(MonthlyTrendPoint::getTotalExpense)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(points.size()), 2, RoundingMode.HALF_UP);

    return MonthlyTrendResponse.builder().points(points).average(average).build();
  }

  @ValidateFamilyAccess
  public DailyStatsResponse getDailyStats(
      @UserUuid CustomUuid userUuid, @FamilyUuid CustomUuid familyUuid, int year, int month) {
    Map<Integer, Map<String, BigDecimal>> expenseByDay =
        dashboardRepository.getDailyExpenseAmountsByMember(familyUuid, year, month);
    Map<Integer, BigDecimal> incomeByDay =
        dashboardRepository.getDailyIncomeAmounts(familyUuid, year, month);

    Set<Integer> daysWithTransactions = new HashSet<>();
    daysWithTransactions.addAll(expenseByDay.keySet());
    daysWithTransactions.addAll(incomeByDay.keySet());

    List<DailyStat> dailyStats = new ArrayList<>();
    BigDecimal totalIncome = BigDecimal.ZERO;
    BigDecimal totalExpense = BigDecimal.ZERO;

    for (Integer day : daysWithTransactions) {
      BigDecimal income = incomeByDay.getOrDefault(day, BigDecimal.ZERO);
      Map<String, BigDecimal> memberExpenses = expenseByDay.getOrDefault(day, Map.of());
      BigDecimal expense =
          memberExpenses.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);

      dailyStats.add(
          DailyStat.builder()
              .date(LocalDate.of(year, month, day))
              .income(income)
              .expense(expense)
              .memberExpenses(toMemberAmounts(memberExpenses))
              .build());

      totalIncome = totalIncome.add(income);
      totalExpense = totalExpense.add(expense);
    }

    dailyStats.sort(Comparator.comparing(DailyStat::getDate));

    return DailyStatsResponse.builder()
        .year(year)
        .month(month)
        .dailyStats(dailyStats)
        .totalIncome(totalIncome)
        .totalExpense(totalExpense)
        .build();
  }

  private List<MemberAmount> toMemberAmounts(Map<String, BigDecimal> amounts) {
    return amounts.entrySet().stream()
        .sorted(Map.Entry.comparingByKey())
        .map(
            entry ->
                MemberAmount.builder().userUuid(entry.getKey()).amount(entry.getValue()).build())
        .toList();
  }

  /**
   * 기준 시각 당시의 한 달 예산 대상 지출 합계를 낸다 (ADR-B31).
   *
   * <p>가족 행을 잠근 뒤 기준 시각을 확정하고, READ COMMITTED 로 그때까지 커밋된 지출과 고치기 전 값을 한 문장에서 읽는다. 먼저 시작한 쓰기가 아직
   * 커밋하지 않았으면 잠금에서 기다린다. 응답 전에 가족의 이력 시각 상한을 기준 시각까지 올려, 뒤따르는 쓰기가 이 시각에 끼어들지 못하게 한다.
   *
   * @param month 대상 달. null 이면 기준 시각의 한국 날짜가 속한 달
   * @param at 기준 시각. null 이면 잠금 뒤의 지금 시각과 상한 가운데 큰 값
   * @throws BusinessException 기준 시각이 지금 시각과 상한 가운데 큰 값보다 뒤면 INVALID_INPUT_VALUE
   */
  @ValidateFamilyAccess
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public BudgetTotalAsOfResponse getBudgetTotalAsOf(
      @UserUuid CustomUuid userUuid,
      @FamilyUuid CustomUuid familyUuid,
      YearMonth month,
      OffsetDateTime at) {
    LocalDateTime ceiling = expenseHistoryClock.lockForRead(familyUuid);
    LocalDateTime base = ceiling;
    if (at != null) {
      base = at.atZoneSameInstant(clock.getZone()).toLocalDateTime().truncatedTo(ChronoUnit.MILLIS);
      if (base.isAfter(ceiling)) {
        throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "기준 시각이 미래입니다");
      }
    }
    YearMonth target =
        month != null
            ? month
            : YearMonth.from(base.atZone(clock.getZone()).withZoneSameInstant(BusinessTime.ZONE));

    Optional<LocalDateTime> startedAt = expenseHistoryGuaranteeRepository.findStartedAt();
    BigDecimal total = null;
    boolean tracked = false;
    if (startedAt.isPresent() && !base.isBefore(startedAt.get())) {
      BudgetTotalAsOfProjection projection =
          dashboardRepository.getBudgetTotalAsOf(
              familyUuid,
              target.atDay(1).atStartOfDay(),
              target.plusMonths(1).atDay(1).atStartOfDay(),
              base);
      tracked = projection.untracked() == 0;
      total = tracked ? projection.total() : null;
    }

    expenseHistoryClock.confirmRead(familyUuid, base);

    return BudgetTotalAsOfResponse.builder()
        .month(target.toString())
        .at(base.atZone(clock.getZone()).toOffsetDateTime())
        .total(total)
        .tracked(tracked)
        .build();
  }
}
