package com.bifos.accountbook.expense.infra.repository.jpa;

import com.bifos.accountbook.expense.domain.entity.Expense;
import com.bifos.accountbook.shared.value.CustomUuid;
import jakarta.persistence.LockModeType;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Expense JPA Repository Spring Data JPA 인터페이스 (Infrastructure Layer) */
public interface ExpenseJpaRepository extends JpaRepository<Expense, Long> {

  Optional<Expense> findByUuid(CustomUuid uuid);

  @Query(
      """
         SELECT e
         FROM Expense e
         WHERE e.uuid = :uuid
         AND e.status = com.bifos.accountbook.expense.domain.value.ExpenseStatus.ACTIVE
      """)
  Optional<Expense> findActiveByUuid(@Param("uuid") CustomUuid uuid);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      """
         SELECT e
         FROM Expense e
         WHERE e.uuid = :uuid
         AND e.status = com.bifos.accountbook.expense.domain.value.ExpenseStatus.ACTIVE
      """)
  Optional<Expense> lockActiveByUuid(@Param("uuid") CustomUuid uuid);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT e FROM Expense e WHERE e.categoryUuid = :categoryUuid ORDER BY e.uuid")
  List<Expense> lockAllByCategoryUuid(@Param("categoryUuid") CustomUuid categoryUuid);

  /** 수정 시각은 DB 시계가 아니라 호출한 쪽이 정한 시각으로 쓴다 (ADR-B31). */
  @Modifying
  @Query(
      "UPDATE Expense e SET e.categoryUuid = :newCategoryUuid, e.updatedAt = :updatedAt"
          + " WHERE e.categoryUuid = :oldCategoryUuid")
  void moveExpenses(
      @Param("oldCategoryUuid") CustomUuid oldCategoryUuid,
      @Param("newCategoryUuid") CustomUuid newCategoryUuid,
      @Param("updatedAt") LocalDateTime updatedAt);

  @Query(
      """
      SELECT e
      FROM Expense e
      WHERE e.family.uuid = :familyUuid
      AND e.status = com.bifos.accountbook.expense.domain.value.ExpenseStatus.ACTIVE
      ORDER BY e.date DESC
      """)
  Page<Expense> findAllByFamilyUuid(@Param("familyUuid") CustomUuid familyUuid, Pageable pageable);

  @Query(
      """
      SELECT e
      FROM Expense e
      WHERE e.family.uuid = :familyUuid
      AND e.date BETWEEN :startDate AND :endDate
      AND e.status = com.bifos.accountbook.expense.domain.value.ExpenseStatus.ACTIVE
      ORDER BY e.date DESC
      """)
  List<Expense> findByFamilyUuidAndDateBetween(
      @Param("familyUuid") CustomUuid familyUuid,
      @Param("startDate") LocalDateTime startDate,
      @Param("endDate") LocalDateTime endDate);

  @Query(
      """
          SELECT COUNT(e)
          FROM Expense e
          WHERE e.family.uuid = :familyUuid
          AND e.status = com.bifos.accountbook.expense.domain.value.ExpenseStatus.ACTIVE
          """)
  int countByFamilyUuid(@Param("familyUuid") CustomUuid familyUuid);

  /**
   * 가족 UUID와 날짜 범위로 예산 합계 조회 예산 알림 체크용 - 예산 제외 플래그가 true인 지출 제외 - 카테고리의 예산 제외 플래그가 true인 지출도 제외 -
   * 반복 지출이 만든 지출 제외. 예산 항목에 속한 카테고리의 지출은 포함한다 (backend/docs/features/budget/design.md). 결제 금액에서
   * 환급액을 뺀 실부담액을 더한다.
   *
   * <p>같은 규칙이 DashboardRepositoryImpl.budgetTarget 과 시각 당시 합계 SQL 에도 있다. 함께 고친다.
   */
  @Query(
      "SELECT COALESCE(SUM(e.amount - e.refundAmount), 0) "
          + "FROM Expense e "
          + "LEFT JOIN Category c ON e.categoryUuid = c.uuid AND c.status = com.bifos.accountbook.category.domain.value.CategoryStatus.ACTIVE "
          + "WHERE e.family.uuid = :familyUuid "
          + "AND e.status = com.bifos.accountbook.expense.domain.value.ExpenseStatus.ACTIVE "
          + "AND e.date >= :startDate AND e.date < :endDateExclusive "
          + "AND e.excludeFromBudget = false "
          + "AND (c.excludeFromBudget IS NULL OR c.excludeFromBudget = false) "
          + "AND e.recurringExpenseUuid IS NULL")
  BigDecimal sumAmountByFamilyUuidAndDateBetween(
      @Param("familyUuid") CustomUuid familyUuid,
      @Param("startDate") LocalDateTime startDate,
      @Param("endDateExclusive") LocalDateTime endDateExclusive);
}
