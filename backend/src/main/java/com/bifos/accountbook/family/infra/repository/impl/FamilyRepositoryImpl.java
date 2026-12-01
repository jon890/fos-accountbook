package com.bifos.accountbook.family.infra.repository.impl;

import com.bifos.accountbook.category.domain.entity.QCategory;
import com.bifos.accountbook.category.domain.value.CategoryStatus;
import com.bifos.accountbook.expense.domain.entity.QExpense;
import com.bifos.accountbook.expense.domain.value.ExpenseStatus;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.entity.QFamily;
import com.bifos.accountbook.family.domain.entity.QFamilyMember;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.family.domain.repository.projection.FamilyWithCountsProjection;
import com.bifos.accountbook.family.domain.value.ExpenseHistoryCutoff;
import com.bifos.accountbook.family.domain.value.FamilyMemberStatus;
import com.bifos.accountbook.family.domain.value.FamilyStatus;
import com.bifos.accountbook.family.infra.repository.jpa.FamilyJpaRepository;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.querydsl.core.types.Projections;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.JPQLQuery;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/** FamilyRepository 구현체 JpaRepository를 내부적으로 사용하여 도메인 인터페이스 구현 */
@Repository
@RequiredArgsConstructor
public class FamilyRepositoryImpl implements FamilyRepository {

  private final FamilyJpaRepository jpaRepository;
  private final JPAQueryFactory queryFactory;
  private final EntityManager entityManager;

  @Override
  public Family save(Family family) {
    return jpaRepository.save(family);
  }

  @Override
  public Optional<Family> findByUuid(CustomUuid uuid) {
    return jpaRepository.findByUuid(uuid);
  }

  @Override
  public Optional<Family> findActiveByUuid(CustomUuid uuid) {
    return jpaRepository.findActiveByUuid(uuid);
  }

  @Override
  public Optional<Family> lockActiveByUuid(CustomUuid uuid) {
    return jpaRepository.lockActiveByUuid(uuid);
  }

  @Override
  public Optional<ExpenseHistoryCutoff> lockExpenseHistoryCutoff(CustomUuid familyUuid) {
    List<?> rows =
        entityManager
            .createNativeQuery(
                "SELECT uuid, expense_history_cutoff FROM families"
                    + " WHERE uuid = :uuid AND status = 'ACTIVE' FOR UPDATE")
            .setParameter("uuid", familyUuid.getValue())
            .getResultList();
    if (rows.isEmpty()) {
      return Optional.empty();
    }
    Object cutoff = ((Object[]) rows.get(0))[1];
    return Optional.of(new ExpenseHistoryCutoff(toLocalDateTime(cutoff)));
  }

  @Override
  public void advanceExpenseHistoryCutoff(CustomUuid familyUuid, LocalDateTime at) {
    // updated_at 을 그대로 다시 써서 MySQL 의 ON UPDATE CURRENT_TIMESTAMP 가 가족의 수정 시각을 바꾸지 않게 한다
    entityManager
        .createNativeQuery(
            "UPDATE families SET expense_history_cutoff = CASE"
                + " WHEN expense_history_cutoff IS NULL OR expense_history_cutoff < :at THEN :at"
                + " ELSE expense_history_cutoff END, updated_at = updated_at WHERE uuid = :uuid")
        .setParameter("at", at)
        .setParameter("uuid", familyUuid.getValue())
        .executeUpdate();
  }

  private static LocalDateTime toLocalDateTime(Object value) {
    if (value == null) {
      return null;
    }
    if (value instanceof Timestamp timestamp) {
      return timestamp.toLocalDateTime();
    }
    return (LocalDateTime) value;
  }

  @Override
  public List<Family> findAllActive() {
    return jpaRepository.findAllActive();
  }

  @Override
  public List<FamilyWithCountsProjection> findFamiliesWithCountsByUserUuid(CustomUuid userUuid) {
    QFamily f = new QFamily("f");
    QFamilyMember fm = new QFamilyMember("fm");
    QFamilyMember fmc = new QFamilyMember("fmc");
    QExpense exp = QExpense.expense;
    QCategory cat = QCategory.category;

    JPQLQuery<Long> memberCountSubQ =
        JPAExpressions.select(fmc.id.count())
            .from(fmc)
            .where(fmc.familyUuid.eq(f.uuid).and(fmc.status.eq(FamilyMemberStatus.ACTIVE)));

    JPQLQuery<Long> expenseCountSubQ =
        JPAExpressions.select(exp.id.count())
            .from(exp)
            .where(exp.familyUuid.eq(f.uuid).and(exp.status.eq(ExpenseStatus.ACTIVE)));

    JPQLQuery<Long> categoryCountSubQ =
        JPAExpressions.select(cat.id.count())
            .from(cat)
            .where(cat.familyUuid.eq(f.uuid).and(cat.status.eq(CategoryStatus.ACTIVE)));

    // Projections.constructor()는 FamilyWithCountsProjection 생성자 파라미터 순서와 일치해야 합니다.
    return queryFactory
        .select(
            Projections.constructor(
                FamilyWithCountsProjection.class,
                f.uuid,
                f.name,
                f.monthlyBudget,
                f.createdAt,
                f.updatedAt,
                memberCountSubQ,
                expenseCountSubQ,
                categoryCountSubQ))
        .from(f)
        .join(fm)
        .on(
            fm.familyUuid
                .eq(f.uuid)
                .and(fm.userUuid.eq(userUuid))
                .and(fm.status.eq(FamilyMemberStatus.ACTIVE)))
        .where(f.status.eq(FamilyStatus.ACTIVE))
        .fetch();
  }
}
