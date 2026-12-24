package com.bifos.accountbook.expense.infra.repository.impl;

import com.bifos.accountbook.expense.domain.entity.Expense;
import com.bifos.accountbook.expense.domain.entity.QExpense;
import com.bifos.accountbook.expense.domain.repository.ExpenseRepository;
import com.bifos.accountbook.expense.domain.value.ExpenseStatus;
import com.bifos.accountbook.expense.infra.repository.jpa.ExpenseJpaRepository;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

/**
 * ExpenseRepository 구현체 - JpaRepository: 기본 CRUD 작업 - QueryDSL: 동적 쿼리 및 복잡한 조건 처리 - 통계 쿼리는
 * DashboardRepository로 분리됨
 */
@Repository
@RequiredArgsConstructor
public class ExpenseRepositoryImpl implements ExpenseRepository {

  private final ExpenseJpaRepository jpaRepository;
  private final JPAQueryFactory queryFactory;
  private final EntityManager entityManager;

  @Override
  public Expense save(Expense expense) {
    return jpaRepository.save(expense);
  }

  @Override
  public Optional<Expense> findByUuid(CustomUuid uuid) {
    return jpaRepository.findByUuid(uuid);
  }

  @Override
  public Optional<Expense> findActiveByUuid(CustomUuid uuid) {
    return jpaRepository.findActiveByUuid(uuid);
  }

  @Override
  public Page<Expense> findAllByFamilyUuid(CustomUuid familyUuid, Pageable pageable) {
    return jpaRepository.findAllByFamilyUuid(familyUuid, pageable);
  }

  @Override
  public List<Expense> findByFamilyUuidAndDateBetween(
      CustomUuid familyUuid, LocalDateTime startDate, LocalDateTime endDate) {
    return jpaRepository.findByFamilyUuidAndDateBetween(familyUuid, startDate, endDate);
  }

  @Override
  public List<Expense> findAllWithDeletedByFamilyUuidAndDate(
      CustomUuid familyUuid, LocalDateTime startDate, LocalDateTime endDateExclusive) {
    QExpense expense = QExpense.expense;
    return queryFactory
        .selectFrom(expense)
        .where(
            expense.family.uuid.eq(familyUuid),
            expense.date.goe(startDate),
            expense.date.lt(endDateExclusive))
        .orderBy(expense.date.asc(), expense.id.asc())
        .fetch();
  }

  @Override
  public List<Expense> findAllWithDeletedByFamilyUuidAndUuidIn(
      CustomUuid familyUuid, Collection<CustomUuid> uuids) {
    if (uuids.isEmpty()) {
      return List.of();
    }
    QExpense expense = QExpense.expense;
    return queryFactory
        .selectFrom(expense)
        .where(expense.family.uuid.eq(familyUuid), expense.uuid.in(uuids))
        .orderBy(expense.date.asc(), expense.id.asc())
        .fetch();
  }

  /**
   * 가족 UUID와 필터링 조건으로 지출 조회 (QueryDSL) - 동적 조건을 BooleanExpression으로 처리 - null 조건은 자동으로 무시됨 - 페이징 지원
   */
  @Override
  public Page<Expense> findByFamilyUuidWithFilters(
      CustomUuid familyUuid,
      CustomUuid categoryUuid,
      CustomUuid paymentMethodUuid,
      LocalDateTime startDate,
      LocalDateTime endDateExclusive,
      Pageable pageable) {

    QExpense expense = QExpense.expense;

    // QueryDSL로 동적 쿼리 실행
    List<Expense> expenses =
        queryFactory
            .selectFrom(expense)
            .where(
                expense.family.uuid.eq(familyUuid),
                expense.status.eq(ExpenseStatus.ACTIVE),
                categoryUuidEq(expense, categoryUuid),
                paymentMethodUuidEq(expense, paymentMethodUuid),
                dateGoe(expense, startDate),
                dateLt(expense, endDateExclusive))
            .orderBy(expense.date.desc(), expense.id.desc())
            .offset(pageable.getOffset())
            .limit(pageable.getPageSize())
            .fetch();

    // 전체 카운트 조회
    Long total =
        queryFactory
            .select(expense.count())
            .from(expense)
            .where(
                expense.family.uuid.eq(familyUuid),
                expense.status.eq(ExpenseStatus.ACTIVE),
                categoryUuidEq(expense, categoryUuid),
                paymentMethodUuidEq(expense, paymentMethodUuid),
                dateGoe(expense, startDate),
                dateLt(expense, endDateExclusive))
            .fetchOne();

    return new PageImpl<>(expenses, pageable, total != null ? total : 0L);
  }

  // ===== 동적 쿼리 조건 메서드 =====

  /** 카테고리 UUID 동적 조건 null이면 조건 미적용 (전체 카테고리) */
  private BooleanExpression categoryUuidEq(QExpense expense, CustomUuid categoryUuid) {
    return categoryUuid != null ? expense.categoryUuid.eq(categoryUuid) : null;
  }

  /** 결제수단 UUID 동적 조건 null이면 조건 미적용 (결제수단이 없는 지출도 포함) */
  private BooleanExpression paymentMethodUuidEq(QExpense expense, CustomUuid paymentMethodUuid) {
    return paymentMethodUuid != null ? expense.paymentMethodUuid.eq(paymentMethodUuid) : null;
  }

  /** 시작 날짜 동적 조건 (>= startDate) null이면 조건 미적용 */
  private BooleanExpression dateGoe(QExpense expense, LocalDateTime startDate) {
    return startDate != null ? expense.date.goe(startDate) : null;
  }

  /** 종료 날짜 동적 조건 (< endDateExclusive) null이면 조건 미적용 */
  private BooleanExpression dateLt(QExpense expense, LocalDateTime endDateExclusive) {
    return endDateExclusive != null ? expense.date.lt(endDateExclusive) : null;
  }

  @Override
  public int countByFamilyUuid(CustomUuid familyUuid) {
    return jpaRepository.countByFamilyUuid(familyUuid);
  }

  @Override
  public BigDecimal sumAmountByFamilyUuidAndDateBetween(
      CustomUuid familyUuid, LocalDateTime startDate, LocalDateTime endDateExclusive) {
    return jpaRepository.sumAmountByFamilyUuidAndDateBetween(
        familyUuid, startDate, endDateExclusive);
  }

  @Override
  public void moveExpenses(
      CustomUuid oldCategoryUuid, CustomUuid newCategoryUuid, LocalDateTime updatedAt) {
    jpaRepository.moveExpenses(oldCategoryUuid, newCategoryUuid, updatedAt);
  }

  @Override
  public Optional<Expense> lockActiveByUuid(CustomUuid uuid) {
    // 같은 트랜잭션에서 미리 읽어 둔 엔티티면 잠금 조회가 낡은 값을 돌려주므로 잠금 뒤 다시 읽는다
    Optional<Expense> locked = jpaRepository.lockActiveByUuid(uuid);
    locked.ifPresent(entityManager::refresh);
    return locked;
  }

  @Override
  public List<Expense> lockAllByCategoryUuid(CustomUuid categoryUuid) {
    List<Expense> locked = jpaRepository.lockAllByCategoryUuid(categoryUuid);
    locked.forEach(entityManager::refresh);
    return locked;
  }

  @Override
  public long softDeleteAllByFamilyUuid(CustomUuid familyUuid) {
    QExpense expense = QExpense.expense;
    return queryFactory
        .update(expense)
        .set(expense.status, ExpenseStatus.DELETED)
        .where(expense.family.uuid.eq(familyUuid).and(expense.status.eq(ExpenseStatus.ACTIVE)))
        .execute();
  }
}
