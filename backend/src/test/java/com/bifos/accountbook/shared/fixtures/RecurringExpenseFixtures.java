package com.bifos.accountbook.shared.fixtures;

import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.recurring.domain.entity.RecurringExpense;
import com.bifos.accountbook.recurring.domain.repository.RecurringExpenseRepository;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseSchedule;
import com.bifos.accountbook.user.domain.entity.User;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * RecurringExpense 도메인 테스트 Fixture
 *
 * <p>반복 지출 생성 및 관리를 담당
 */
public class RecurringExpenseFixtures {

  private final RecurringExpenseRepository recurringExpenseRepository;
  private final UserFixtures userFixtures;

  public RecurringExpenseFixtures(
      RecurringExpenseRepository recurringExpenseRepository, UserFixtures userFixtures) {
    this.recurringExpenseRepository = recurringExpenseRepository;
    this.userFixtures = userFixtures;
  }

  /**
   * RecurringExpense Builder 시작점
   *
   * @param family 반복 지출이 속할 가족
   * @param category 반복 지출 카테고리
   */
  public RecurringExpenseBuilder recurringExpense(Family family, Category category) {
    return new RecurringExpenseBuilder(
        recurringExpenseRepository, family, category, userFixtures.getDefaultUser());
  }

  /** RecurringExpense Builder - 반복 지출 생성 */
  public static class RecurringExpenseBuilder {
    private String name = "Test Recurring Expense";
    private BigDecimal amount = BigDecimal.valueOf(50000);
    private int dayOfMonth = 15;
    private RecurringExpenseSchedule schedule;
    private LocalDate effectiveFrom;
    private User user;

    private final RecurringExpenseRepository recurringExpenseRepository;
    private final Family family;
    private final Category category;

    RecurringExpenseBuilder(
        RecurringExpenseRepository recurringExpenseRepository,
        Family family,
        Category category,
        User defaultUser) {
      this.recurringExpenseRepository = recurringExpenseRepository;
      this.family = family;
      this.category = category;
      this.user = defaultUser;
    }

    public RecurringExpenseBuilder name(String name) {
      this.name = name;
      return this;
    }

    public RecurringExpenseBuilder amount(BigDecimal amount) {
      this.amount = amount;
      return this;
    }

    public RecurringExpenseBuilder dayOfMonth(int dayOfMonth) {
      this.dayOfMonth = dayOfMonth;
      return this;
    }

    /** 납부 주기 기능 뒤에 저장한 설정을 만든다. 부르지 않으면 적용 시작일이 없는 기존 설정이다. */
    public RecurringExpenseBuilder schedule(
        RecurringExpenseSchedule schedule, LocalDate effectiveFrom) {
      this.schedule = schedule;
      this.effectiveFrom = effectiveFrom;
      return this;
    }

    public RecurringExpenseBuilder user(User user) {
      this.user = user;
      return this;
    }

    public RecurringExpense build() {
      if (schedule != null) {
        return recurringExpenseRepository.save(
            RecurringExpense.register(
                family.getUuid(),
                category.getUuid().getValue(),
                user.getUuid(),
                name,
                amount,
                schedule,
                effectiveFrom));
      }
      RecurringExpense recurringExpense =
          RecurringExpense.builder()
              .familyUuid(family.getUuid().getValue())
              .categoryUuid(category.getUuid().getValue())
              .userUuid(user.getUuid().getValue())
              .name(name)
              .amount(amount)
              .dayOfMonth(dayOfMonth)
              .build();
      return recurringExpenseRepository.save(recurringExpense);
    }
  }
}
