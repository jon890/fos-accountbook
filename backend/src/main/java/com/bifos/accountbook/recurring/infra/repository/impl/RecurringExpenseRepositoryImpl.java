package com.bifos.accountbook.recurring.infra.repository.impl;

import com.bifos.accountbook.expense.domain.entity.QExpense;
import com.bifos.accountbook.recurring.domain.entity.QRecurringExpense;
import com.bifos.accountbook.recurring.domain.entity.RecurringExpense;
import com.bifos.accountbook.recurring.domain.repository.RecurringExpenseRepository;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseStatus;
import com.bifos.accountbook.recurring.infra.repository.jpa.RecurringExpenseJpaRepository;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.impl.JPAQueryFactory;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class RecurringExpenseRepositoryImpl implements RecurringExpenseRepository {

  private final RecurringExpenseJpaRepository jpaRepository;
  private final JPAQueryFactory queryFactory;

  private static final QRecurringExpense recurringExpense = QRecurringExpense.recurringExpense;

  @Override
  public RecurringExpense save(RecurringExpense recurringExpense) {
    return jpaRepository.save(recurringExpense);
  }

  @Override
  public Optional<RecurringExpense> findActiveByUuid(CustomUuid uuid) {
    return jpaRepository.findActiveByUuid(uuid);
  }

  @Override
  public List<RecurringExpense> findAllActiveByFamilyUuid(String familyUuid) {
    return queryFactory
        .selectFrom(recurringExpense)
        .where(
            recurringExpense.familyUuid.eq(familyUuid),
            recurringExpense.status.eq(RecurringExpenseStatus.ACTIVE))
        .orderBy(recurringExpense.id.asc())
        .fetch();
  }

  @Override
  public Optional<RecurringExpense> findActiveByFamilyUuidAndUuid(
      CustomUuid familyUuid, CustomUuid uuid) {
    return findActiveByUuid(uuid)
        .filter(found -> found.getFamilyUuid().equals(familyUuid.getValue()));
  }

  @Override
  public List<ActiveKey> findAllActiveKeys() {
    return findActiveKeys(null);
  }

  @Override
  public List<ActiveKey> findActiveKeysWithEffectiveFrom() {
    return findActiveKeys(recurringExpense.effectiveFrom.isNotNull());
  }

  private List<ActiveKey> findActiveKeys(BooleanExpression condition) {
    return queryFactory
        .select(recurringExpense.familyUuid, recurringExpense.uuid)
        .from(recurringExpense)
        .where(recurringExpense.status.eq(RecurringExpenseStatus.ACTIVE), condition)
        .orderBy(recurringExpense.id.asc())
        .fetch()
        .stream()
        .map(
            row ->
                new ActiveKey(
                    CustomUuid.from(row.get(recurringExpense.familyUuid)),
                    row.get(recurringExpense.uuid)))
        .toList();
  }

  @Override
  public boolean existsByRecurringExpenseUuidAndYearMonth(
      String recurringExpenseUuid, String yearMonth) {
    QExpense expense = QExpense.expense;

    Integer result =
        queryFactory
            .selectOne()
            .from(expense)
            .where(
                expense.recurringExpenseUuid.eq(recurringExpenseUuid),
                expense.yearMonth.eq(yearMonth))
            .fetchFirst();

    return result != null;
  }

  @Override
  public Set<RecordedMonth> findRecordedMonths(
      Collection<CustomUuid> uuids, Collection<YearMonth> months) {
    if (uuids.isEmpty() || months.isEmpty()) {
      return Set.of();
    }
    QExpense expense = QExpense.expense;

    return queryFactory
        .select(expense.recurringExpenseUuid, expense.yearMonth)
        .from(expense)
        .where(
            expense.recurringExpenseUuid.in(uuids.stream().map(CustomUuid::getValue).toList()),
            expense.yearMonth.in(months.stream().map(YearMonth::toString).toList()))
        .fetch()
        .stream()
        .map(
            row ->
                new RecordedMonth(
                    CustomUuid.from(row.get(expense.recurringExpenseUuid)),
                    YearMonth.parse(row.get(expense.yearMonth))))
        .collect(Collectors.toSet());
  }

  @Override
  public void moveRecurringExpenses(CustomUuid oldCategoryUuid, CustomUuid newCategoryUuid) {
    queryFactory
        .update(recurringExpense)
        .set(recurringExpense.categoryUuid, newCategoryUuid.getValue())
        .where(
            recurringExpense.categoryUuid.eq(oldCategoryUuid.getValue()),
            recurringExpense.status.eq(RecurringExpenseStatus.ACTIVE))
        .execute();
  }
}
