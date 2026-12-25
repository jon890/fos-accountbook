package com.bifos.accountbook.dashboard.infra.repository.impl;

import com.bifos.accountbook.budgetitem.domain.entity.QBudgetItemCategory;
import com.bifos.accountbook.category.domain.entity.QCategory;
import com.bifos.accountbook.category.domain.value.CategoryStatus;
import com.bifos.accountbook.dashboard.domain.repository.DashboardRepository;
import com.bifos.accountbook.dashboard.domain.repository.projection.BudgetTotalAsOfProjection;
import com.bifos.accountbook.dashboard.domain.repository.projection.MonthlyTrendProjection;
import com.bifos.accountbook.dashboard.infra.repository.projection.MonthlyTrendProjectionImpl;
import com.bifos.accountbook.expense.domain.entity.QExpense;
import com.bifos.accountbook.expense.domain.repository.projection.CategoryExpenseProjection;
import com.bifos.accountbook.expense.domain.value.ExpenseStatus;
import com.bifos.accountbook.expense.infra.repository.projection.CategoryExpenseProjectionImpl;
import com.bifos.accountbook.income.domain.entity.QIncome;
import com.bifos.accountbook.income.domain.value.IncomeStatus;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.querydsl.core.Tuple;
import com.querydsl.core.types.Expression;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.core.types.dsl.NumberExpression;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** 대시보드 통계 Repository 구현체 - QueryDSL 기반으로 복잡한 통계 쿼리 실행 - 타입 안전한 쿼리 작성 - 동적 조건 처리 */
@Repository
@RequiredArgsConstructor
public class DashboardRepositoryImpl implements DashboardRepository {

  /**
   * 지출마다 기준 시각 뒤의 가장 이른 고치기 전 값(같은 시각이면 id 가 작은 것)을 붙여 당시 값으로 합한다. 같은 문장이 고치기 전 값 없이 수정 시각만 오른 지출
   * 수를 함께 센다. H2(MySQL 모드)와 MySQL 에서 함께 돈다.
   */
  private static final String BUDGET_TOTAL_AS_OF_SQL =
      """
      SELECT
        COALESCE(SUM(CASE
          WHEN COALESCE(r.status, e.status) = 'ACTIVE'
           AND COALESCE(r.`date`, e.`date`) >= :startInclusive
           AND COALESCE(r.`date`, e.`date`) < :endExclusive
           AND COALESCE(r.exclude_from_budget, e.exclude_from_budget) = FALSE
           AND e.recurring_expense_uuid IS NULL
           AND (c.exclude_from_budget IS NULL OR c.exclude_from_budget = FALSE)
          THEN COALESCE(r.amount, e.amount) - COALESCE(r.refund_amount, e.refund_amount)
          ELSE 0 END), 0) AS total,
        COALESCE(SUM(CASE WHEN r.id IS NULL AND e.updated_at > :at THEN 1 ELSE 0 END), 0)
          AS untracked
      FROM expenses e
      LEFT JOIN expense_revisions r ON r.id = (
        SELECT r2.id FROM expense_revisions r2
        WHERE r2.expense_uuid = e.uuid AND r2.changed_at > :at
        ORDER BY r2.changed_at, r2.id
        LIMIT 1)
      LEFT JOIN categories c
        ON c.uuid = COALESCE(r.category_uuid, e.category_uuid) AND c.status = 'ACTIVE'
      WHERE e.family_uuid = :familyUuid AND e.created_at <= :at
      """;

  private final JPAQueryFactory queryFactory;
  private final EntityManager entityManager;

  /**
   * 카테고리별 지출 통계 조회 (QueryDSL) - LEFT JOIN으로 카테고리 정보 결합 - GROUP BY로 카테고리별 집계 - SUM, COUNT 집계 함수 사용 -
   * 동적 조건 처리 (BooleanExpression)
   */
  @Override
  public List<CategoryExpenseProjection> getCategoryExpenseStats(
      CustomUuid familyUuid,
      CustomUuid categoryUuid,
      LocalDateTime startDate,
      LocalDateTime endDate) {

    return getCategoryExpenseStatsWithEndDateCondition(
        familyUuid, categoryUuid, startDate, dateLoe(QExpense.expense, endDate));
  }

  @Override
  public List<CategoryExpenseProjection> getCategoryExpenseStatsBefore(
      CustomUuid familyUuid,
      CustomUuid categoryUuid,
      LocalDateTime startDate,
      LocalDateTime endDate) {

    return getCategoryExpenseStatsWithEndDateCondition(
        familyUuid, categoryUuid, startDate, dateLt(QExpense.expense, endDate));
  }

  private List<CategoryExpenseProjection> getCategoryExpenseStatsWithEndDateCondition(
      CustomUuid familyUuid,
      CustomUuid categoryUuid,
      LocalDateTime startDate,
      BooleanExpression endDateCondition) {

    QExpense expense = QExpense.expense;
    QCategory category = QCategory.category;

    // QueryDSL로 카테고리별 통계 조회 (Tuple 사용)
    List<Tuple> tuples =
        queryFactory
            .select(
                expense.categoryUuid,
                category.name,
                category.icon,
                category.color,
                netAmount(expense).sum(),
                expense.id.count())
            .from(expense)
            .leftJoin(category)
            .on(
                expense
                    .categoryUuid
                    .eq(category.uuid)
                    .and(category.status.eq(CategoryStatus.ACTIVE)))
            .where(
                expense.family.uuid.eq(familyUuid),
                expense.status.eq(ExpenseStatus.ACTIVE),
                categoryUuidEq(expense, categoryUuid),
                dateGoe(expense, startDate),
                endDateCondition)
            .groupBy(expense.categoryUuid, category.name, category.icon, category.color)
            .orderBy(netAmount(expense).sum().desc())
            .fetch();

    // Tuple을 Projection 객체로 변환
    return tuples.stream()
        .map(
            tuple -> {
              CustomUuid catUuid = tuple.get(expense.categoryUuid);
              String catName = tuple.get(category.name);
              String catIcon = tuple.get(category.icon);
              String catColor = tuple.get(category.color);
              BigDecimal totalAmt = tuple.get(netAmount(expense).sum());
              Long cnt = tuple.get(expense.id.count());

              return new CategoryExpenseProjectionImpl(
                  catUuid != null ? catUuid.getValue() : "UNKNOWN",
                  catName != null ? catName : "미분류",
                  catIcon != null ? catIcon : "❓",
                  catColor != null ? catColor : "#999999",
                  totalAmt != null ? totalAmt : BigDecimal.ZERO,
                  cnt != null ? cnt : 0L);
            })
        .map(impl -> (CategoryExpenseProjection) impl)
        .toList();
  }

  /** 전체 지출 합계 조회 (QueryDSL) - SUM 집계 함수 사용 - 동적 조건 처리 - COALESCE로 null 처리 */
  @Override
  public BigDecimal getTotalExpenseAmount(
      CustomUuid familyUuid,
      CustomUuid categoryUuid,
      LocalDateTime startDate,
      LocalDateTime endDate) {

    QExpense expense = QExpense.expense;

    BigDecimal result =
        queryFactory
            .select(netAmount(expense).sum().coalesce(BigDecimal.ZERO))
            .from(expense)
            .where(
                expense.family.uuid.eq(familyUuid),
                expense.status.eq(ExpenseStatus.ACTIVE),
                categoryUuidEq(expense, categoryUuid),
                dateGoe(expense, startDate),
                dateLoe(expense, endDate))
            .fetchOne();

    return result != null ? result : BigDecimal.ZERO;
  }

  /**
   * 실부담액. 결제 금액에서 환급액을 뺀 값이다. 지출을 더하는 이 클래스의 쿼리는 모두 이 식을 쓴다.
   *
   * <p>같은 식이 Expense.getNetAmount, ExpenseJpaRepository.sumAmountByFamilyUuidAndDateBetween, 시각 당시
   * 합계 SQL(BUDGET_TOTAL_AS_OF_SQL)에도 있다. 함께 고친다.
   */
  private static NumberExpression<BigDecimal> netAmount(QExpense expense) {
    return expense.amount.subtract(expense.refundAmount);
  }

  // ===== 동적 쿼리 조건 메서드 =====

  /** 카테고리 UUID 동적 조건 null이면 조건 미적용 (전체 카테고리) */
  private BooleanExpression categoryUuidEq(QExpense expense, CustomUuid categoryUuid) {
    return categoryUuid != null ? expense.categoryUuid.eq(categoryUuid) : null;
  }

  /** 시작 날짜 동적 조건 (>= startDate) null이면 조건 미적용 */
  private BooleanExpression dateGoe(QExpense expense, LocalDateTime startDate) {
    return startDate != null ? expense.date.goe(startDate) : null;
  }

  /** 종료 날짜 동적 조건 (<= endDate) null이면 조건 미적용 */
  private BooleanExpression dateLoe(QExpense expense, LocalDateTime endDate) {
    return endDate != null ? expense.date.loe(endDate) : null;
  }

  /** 종료 날짜 동적 조건 (< endDate) null이면 조건 미적용 */
  private BooleanExpression dateLt(QExpense expense, LocalDateTime endDate) {
    return endDate != null ? expense.date.lt(endDate) : null;
  }

  /** 특정 월의 예산 항목별 지출 합계 조회 (QueryDSL). 카테고리의 예산 제외 표시와 반복 지출 여부는 보지 않는다. */
  @Override
  public Map<String, BigDecimal> getMonthlyExpenseAmountsByBudgetItem(
      CustomUuid familyUuid, int year, int month) {
    QExpense expense = QExpense.expense;
    QBudgetItemCategory budgetItemCategory = QBudgetItemCategory.budgetItemCategory;

    List<Tuple> rows =
        queryFactory
            .select(budgetItemCategory.budgetItemUuid, netAmount(expense).sum())
            .from(expense)
            .join(budgetItemCategory)
            .on(budgetItemCategory.categoryUuid.eq(expense.categoryUuid))
            .where(
                expense.family.uuid.eq(familyUuid),
                expense.status.eq(ExpenseStatus.ACTIVE),
                expense.date.year().eq(year),
                expense.date.month().eq(month),
                expense.excludeFromBudget.eq(false))
            .groupBy(budgetItemCategory.budgetItemUuid)
            .fetch();

    Map<String, BigDecimal> amounts = new HashMap<>();
    for (Tuple row : rows) {
      CustomUuid budgetItemUuid = row.get(budgetItemCategory.budgetItemUuid);
      BigDecimal amount = row.get(netAmount(expense).sum());
      if (budgetItemUuid != null && amount != null) {
        amounts.put(budgetItemUuid.getValue(), amount);
      }
    }
    return amounts;
  }

  /**
   * 특정 월의 예산 합계 조회 (QueryDSL) - YEAR(date), MONTH(date) 조건 사용 - ACTIVE 상태만 집계 - 예산 제외 플래그가 true인 지출
   * 제외 - 카테고리의 예산 제외 플래그가 true인 지출도 제외 - 반복 지출이 만든 지출 제외. 예산 항목에 속한 카테고리의 지출은 포함한다.
   *
   * <p>같은 규칙이 ExpenseJpaRepository.sumAmountByFamilyUuidAndDateBetween 과 이 클래스의 시각 당시 합계
   * SQL(BUDGET_TOTAL_AS_OF_SQL) 에도 있다. 함께 고친다.
   */
  @Override
  public BigDecimal getMonthlyExpenseAmount(CustomUuid familyUuid, int year, int month) {

    QExpense expense = QExpense.expense;
    QCategory category = QCategory.category;

    BigDecimal result =
        queryFactory
            .select(netAmount(expense).sum().coalesce(BigDecimal.ZERO))
            .from(expense)
            .leftJoin(category)
            .on(
                expense
                    .categoryUuid
                    .eq(category.uuid)
                    .and(category.status.eq(CategoryStatus.ACTIVE)))
            .where(
                expense.family.uuid.eq(familyUuid),
                expense.date.year().eq(year),
                expense.date.month().eq(month),
                budgetTarget(expense, category))
            .fetchOne();

    return result != null ? result : BigDecimal.ZERO;
  }

  /**
   * 특정 월의 생활비 합계 조회 (QueryDSL). 예산 합계 규칙에 「카테고리가 예산 항목에 속하지 않음」 을 더한 것이다.
   *
   * <p>예산 합계 규칙은 getMonthlyExpenseAmount 와 같다. 함께 고친다.
   */
  @Override
  public BigDecimal getMonthlyLivingExpenseAmount(CustomUuid familyUuid, int year, int month) {

    QExpense expense = QExpense.expense;
    QCategory category = QCategory.category;
    QBudgetItemCategory budgetItemCategory = QBudgetItemCategory.budgetItemCategory;

    BigDecimal result =
        queryFactory
            .select(netAmount(expense).sum().coalesce(BigDecimal.ZERO))
            .from(expense)
            .leftJoin(category)
            .on(
                expense
                    .categoryUuid
                    .eq(category.uuid)
                    .and(category.status.eq(CategoryStatus.ACTIVE)))
            .where(
                expense.family.uuid.eq(familyUuid),
                expense.date.year().eq(year),
                expense.date.month().eq(month),
                budgetTarget(expense, category),
                JPAExpressions.selectOne()
                    .from(budgetItemCategory)
                    .where(budgetItemCategory.categoryUuid.eq(expense.categoryUuid))
                    .notExists())
            .fetchOne();

    return result != null ? result : BigDecimal.ZERO;
  }

  /**
   * 예산 대상 지출 조건 (backend/docs/features/budget/design.md). 지운 지출, 거래의 예산 제외, 활성 카테고리의 예산 제외, 반복지출이
   * 만든 지출을 뺀다. 카테고리는 활성 카테고리만 LEFT JOIN 하므로 지운 카테고리의 지출은 제외가 아닌 것으로 센다.
   *
   * <p>예산 합계, 생활비 합계, 카테고리별 합계가 함께 쓴다. 같은 규칙이
   * ExpenseJpaRepository.sumAmountByFamilyUuidAndDateBetween 과 시각 당시 합계
   * SQL(BUDGET_TOTAL_AS_OF_SQL)에도 있다. 함께 고친다.
   */
  private static BooleanExpression budgetTarget(QExpense expense, QCategory category) {
    return expense
        .status
        .eq(ExpenseStatus.ACTIVE)
        .and(expense.excludeFromBudget.eq(false))
        .and(category.excludeFromBudget.isNull().or(category.excludeFromBudget.eq(false)))
        .and(expense.recurringExpenseUuid.isNull());
  }

  @Override
  public Map<String, BigDecimal> getMonthlyBudgetExpenseAmountsByCategory(
      CustomUuid familyUuid, int year, int month) {
    QExpense expense = QExpense.expense;
    QCategory category = QCategory.category;

    List<Tuple> rows =
        queryFactory
            .select(expense.categoryUuid, netAmount(expense).sum())
            .from(expense)
            .leftJoin(category)
            .on(
                expense
                    .categoryUuid
                    .eq(category.uuid)
                    .and(category.status.eq(CategoryStatus.ACTIVE)))
            .where(
                expense.family.uuid.eq(familyUuid),
                expense.date.year().eq(year),
                expense.date.month().eq(month),
                budgetTarget(expense, category))
            .groupBy(expense.categoryUuid)
            .fetch();

    Map<String, BigDecimal> amounts = new HashMap<>();
    for (Tuple row : rows) {
      CustomUuid categoryUuid = row.get(expense.categoryUuid);
      BigDecimal amount = row.get(netAmount(expense).sum());
      if (categoryUuid != null && amount != null) {
        amounts.put(categoryUuid.getValue(), amount);
      }
    }
    return amounts;
  }

  /** 특정 월의 수입 합계 조회 (QueryDSL) - YEAR(date), MONTH(date) 조건 사용 - ACTIVE 상태만 집계 */
  @Override
  public BigDecimal getMonthlyIncomeAmount(CustomUuid familyUuid, int year, int month) {

    QIncome income = QIncome.income;

    BigDecimal result =
        queryFactory
            .select(income.amount.sum().coalesce(BigDecimal.ZERO))
            .from(income)
            .where(
                income.family.uuid.eq(familyUuid),
                income.status.eq(IncomeStatus.ACTIVE),
                income.date.year().eq(year),
                income.date.month().eq(month))
            .fetchOne();

    return result != null ? result : BigDecimal.ZERO;
  }

  @Override
  public Map<Integer, Map<String, BigDecimal>> getDailyExpenseAmountsByMember(
      CustomUuid familyUuid, int year, int month) {
    QExpense expense = QExpense.expense;

    List<Tuple> tuples =
        queryFactory
            .select(expense.date.dayOfMonth(), expense.userUuid, netAmount(expense).sum())
            .from(expense)
            .where(
                expense.family.uuid.eq(familyUuid),
                expense.status.eq(ExpenseStatus.ACTIVE),
                expense.date.year().eq(year),
                expense.date.month().eq(month))
            .groupBy(expense.date.dayOfMonth(), expense.userUuid)
            .fetch();

    Map<Integer, Map<String, BigDecimal>> amountsByDay = new HashMap<>();
    for (Tuple tuple : tuples) {
      Integer day = tuple.get(expense.date.dayOfMonth());
      CustomUuid userUuid = tuple.get(expense.userUuid);
      BigDecimal amount = tuple.get(netAmount(expense).sum());
      if (day != null && userUuid != null) {
        amountsByDay
            .computeIfAbsent(day, ignored -> new HashMap<>())
            .put(userUuid.getValue(), amount != null ? amount : BigDecimal.ZERO);
      }
    }
    return amountsByDay;
  }

  @Override
  public Map<Integer, BigDecimal> getDailyIncomeAmounts(
      CustomUuid familyUuid, int year, int month) {
    QIncome income = QIncome.income;

    List<Tuple> tuples =
        queryFactory
            .select(income.date.dayOfMonth(), income.amount.sum())
            .from(income)
            .where(
                income.family.uuid.eq(familyUuid),
                income.status.eq(IncomeStatus.ACTIVE),
                income.date.year().eq(year),
                income.date.month().eq(month))
            .groupBy(income.date.dayOfMonth())
            .fetch();

    return toAmountByDayMap(tuples, income.date.dayOfMonth(), income.amount.sum());
  }

  @Override
  public List<MonthlyTrendProjection> getMonthlyExpenseTrend(
      CustomUuid familyUuid, LocalDateTime from, LocalDateTime to) {

    QExpense expense = QExpense.expense;

    List<Tuple> tuples =
        queryFactory
            .select(expense.date.year(), expense.date.month(), netAmount(expense).sum())
            .from(expense)
            .where(
                expense.family.uuid.eq(familyUuid),
                expense.status.eq(ExpenseStatus.ACTIVE),
                expense.date.goe(from),
                expense.date.lt(to))
            .groupBy(expense.date.year(), expense.date.month())
            .orderBy(expense.date.year().asc(), expense.date.month().asc())
            .fetch();

    return tuples.stream()
        .<MonthlyTrendProjection>map(
            tuple -> {
              Integer year = tuple.get(expense.date.year());
              Integer month = tuple.get(expense.date.month());
              BigDecimal total = tuple.get(netAmount(expense).sum());
              return new MonthlyTrendProjectionImpl(
                  year != null ? year : 0,
                  month != null ? month : 0,
                  total != null ? total : BigDecimal.ZERO);
            })
        .toList();
  }

  private <T> Map<Integer, BigDecimal> toAmountByDayMap(
      List<Tuple> tuples,
      Expression<Integer> dayExpression,
      Expression<BigDecimal> amountExpression) {

    Map<Integer, BigDecimal> amountByDay = new HashMap<>();
    for (Tuple tuple : tuples) {
      Integer day = tuple.get(dayExpression);
      BigDecimal amount = tuple.get(amountExpression);
      if (day != null) {
        amountByDay.put(day, amount != null ? amount : BigDecimal.ZERO);
      }
    }
    return amountByDay;
  }

  @Override
  public BudgetTotalAsOfProjection getBudgetTotalAsOf(
      CustomUuid familyUuid,
      LocalDateTime startInclusive,
      LocalDateTime endExclusive,
      LocalDateTime at) {
    Object[] row =
        (Object[])
            entityManager
                .createNativeQuery(BUDGET_TOTAL_AS_OF_SQL)
                .setParameter("familyUuid", familyUuid.getValue())
                .setParameter("startInclusive", startInclusive)
                .setParameter("endExclusive", endExclusive)
                .setParameter("at", at)
                .getSingleResult();
    BigDecimal total = row[0] == null ? BigDecimal.ZERO : new BigDecimal(row[0].toString());
    long untracked = row[1] == null ? 0 : ((Number) row[1]).longValue();
    return new BudgetTotalAsOfProjection(total, untracked);
  }
}
