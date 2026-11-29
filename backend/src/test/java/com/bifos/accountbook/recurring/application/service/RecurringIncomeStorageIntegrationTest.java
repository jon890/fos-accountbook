package com.bifos.accountbook.recurring.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.bifos.accountbook.category.application.service.CategoryService;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.entity.FamilyMember;
import com.bifos.accountbook.family.domain.repository.FamilyMemberRepository;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.recurring.application.service.RecurringIncomeService.Settings;
import com.bifos.accountbook.recurring.domain.entity.RecurringIncome;
import com.bifos.accountbook.recurring.domain.entity.RecurringIncomeRun;
import com.bifos.accountbook.recurring.domain.repository.RecurringIncomeRepository;
import com.bifos.accountbook.recurring.domain.repository.RecurringIncomeRunRepository;
import com.bifos.accountbook.recurring.domain.value.RecurringIncomeSchedule;
import com.bifos.accountbook.recurring.domain.value.RecurringIncomeStatus;
import com.bifos.accountbook.shared.TestFixturesSupport;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.support.TransactionTemplate;

@Import(RecurringIncomeStorageIntegrationTest.FixedClockConfig.class)
class RecurringIncomeStorageIntegrationTest extends TestFixturesSupport {

  private static final LocalDate NEXT_BUSINESS_DATE = LocalDate.of(2026, 4, 2);
  private static final BigDecimal AMOUNT = new BigDecimal("1234567.89");

  @Autowired private RecurringIncomeService service;
  @Autowired private RecurringIncomeRepository repository;
  @Autowired private RecurringIncomeRunRepository runRepository;
  @Autowired private CategoryService categoryService;
  @Autowired private CategoryRepository categoryRepository;
  @Autowired private FamilyMemberRepository familyMemberRepository;
  @Autowired private FamilyRepository familyRepository;
  @Autowired private TransactionTemplate transactionTemplate;

  private User owner;
  private Family family;
  private Category incomeCategory;

  @BeforeEach
  void setUpFamily() {
    owner = fixtures.users.user().build();
    family = fixtures.families.family().owner(owner).build();
    categoryService.createDefaultCategoriesForFamily(family.getUuid());
    incomeCategory =
        fixtures.categories.category(family).name("월세 수입").type(CategoryType.INCOME).build();
  }

  @Test
  void storesExactAmountWithIncomeCategoryAndNextKoreanBusinessDate() {
    RecurringIncome created = createIncome();
    RecurringIncome stored =
        repository.findActiveByFamilyUuidAndUuid(family.getUuid(), created.getUuid()).orElseThrow();
    assertThat(stored.getCategoryUuid()).isEqualTo(incomeCategory.getUuid());
    assertThat(stored.getUserUuid()).isEqualTo(owner.getUuid());
    assertThat(stored.getAmount()).isEqualByComparingTo(AMOUNT);
    assertThat(stored.getEffectiveFrom()).isEqualTo(NEXT_BUSINESS_DATE);
    assertThat(stored.getDayOfMonth()).isEqualTo(31);
    assertThat(stored.getCreatedAt()).isNotNull();
    assertThat(stored.getUpdatedAt()).isNotNull();
  }

  @Test
  void refusesExpenseAndOtherFamilyCategories() {
    Category expense = fixtures.categories.category(family).name("교통").build();
    User otherUser = fixtures.users.user().build();
    Family otherFamily = fixtures.families.family().owner(otherUser).build();
    Category otherIncome =
        fixtures.categories.category(otherFamily).name("급여").type(CategoryType.INCOME).build();

    assertThatThrownBy(
            () ->
                service.create(
                    owner.getUuid(),
                    family.getUuid(),
                    new Settings(
                        expense.getUuid(), "월세", AMOUNT, RecurringIncomeSchedule.lastDay())))
        .isInstanceOfSatisfying(
            BusinessException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.CATEGORY_TYPE_MISMATCH));

    var created = createIncome();
    assertThatThrownBy(
            () ->
                service.update(
                    owner.getUuid(),
                    family.getUuid(),
                    created.getUuid(),
                    new Settings(otherIncome.getUuid(), null, null, null)))
        .isInstanceOfSatisfying(
            BusinessException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.ACCESS_DENIED));
    assertThat(repository.findActiveByFamilyUuidAndUuid(family.getUuid(), created.getUuid()))
        .get()
        .extracting(RecurringIncome::getCategoryUuid)
        .isEqualTo(incomeCategory.getUuid());
  }

  @Test
  void changesEffectiveDateOnlyWhenScheduleChanges() {
    LocalDate previousEffectiveDate = LocalDate.of(2026, 3, 1);
    var income =
        repository.save(
            RecurringIncome.builder()
                .familyUuid(family.getUuid())
                .categoryUuid(incomeCategory.getUuid())
                .userUuid(owner.getUuid())
                .name("월세")
                .amount(AMOUNT)
                .schedule(new RecurringIncomeSchedule(31))
                .effectiveFrom(previousEffectiveDate)
                .build());
    var uuid = income.getUuid();
    service.update(
        owner.getUuid(),
        family.getUuid(),
        uuid,
        new Settings(null, null, BigDecimal.valueOf(200), null));
    var changedAmount = stored(uuid);
    assertThat(changedAmount.getEffectiveFrom()).isEqualTo(previousEffectiveDate);
    assertThat(changedAmount.getAmount()).isEqualByComparingTo("200");

    service.update(
        owner.getUuid(),
        family.getUuid(),
        uuid,
        new Settings(null, null, null, new RecurringIncomeSchedule(31)));
    assertThat(stored(uuid).getEffectiveFrom()).isEqualTo(previousEffectiveDate);

    service.update(
        owner.getUuid(),
        family.getUuid(),
        uuid,
        new Settings(null, null, null, RecurringIncomeSchedule.lastDay()));
    var lastDay = stored(uuid);
    assertThat(lastDay.getEffectiveFrom()).isEqualTo(NEXT_BUSINESS_DATE);
    assertThat(lastDay.getDayOfMonth()).isZero();
  }

  @Test
  void activeMembersCanManageSettingsButLeftMembersAndOtherFamiliesCannot() {
    var income = createIncome();
    var uuid = income.getUuid();
    User member = fixtures.users.user().build();
    final FamilyMember membership =
        familyMemberRepository.save(
            FamilyMember.builder().familyUuid(family.getUuid()).userUuid(member.getUuid()).build());
    User outsider = fixtures.users.user().build();
    Family anotherFamily = fixtures.families.family().owner(outsider).build();

    assertThatThrownBy(() -> service.end(outsider.getUuid(), family.getUuid(), uuid))
        .isInstanceOfSatisfying(
            BusinessException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.NOT_FAMILY_MEMBER));
    assertThatThrownBy(() -> service.end(outsider.getUuid(), anotherFamily.getUuid(), uuid))
        .isInstanceOfSatisfying(
            BusinessException.class,
            error ->
                assertThat(error.getErrorCode()).isEqualTo(ErrorCode.RECURRING_INCOME_NOT_FOUND));

    assertThat(
            service
                .update(
                    member.getUuid(), family.getUuid(), uuid, new Settings(null, "급여", null, null))
                .name())
        .isEqualTo("급여");
    membership.leave();
    familyMemberRepository.save(membership);
    assertThatThrownBy(() -> service.end(member.getUuid(), family.getUuid(), uuid))
        .isInstanceOfSatisfying(
            BusinessException.class,
            error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.NOT_FAMILY_MEMBER));
    service.end(owner.getUuid(), family.getUuid(), uuid);
    assertThat(repository.findActiveByFamilyUuidAndUuid(family.getUuid(), uuid)).isEmpty();
  }

  @Test
  void storesOneRunPerMonthAndPreservesItWhenSettingEnds() {
    var income = createIncome();
    YearMonth april = YearMonth.of(2026, 4);
    YearMonth may = april.plusMonths(1);
    runRepository.save(new RecurringIncomeRun(income, april, april.atEndOfMonth()));
    assertThatThrownBy(
            () -> runRepository.save(new RecurringIncomeRun(income, april, april.atEndOfMonth())))
        .isInstanceOf(DataIntegrityViolationException.class);
    runRepository.save(new RecurringIncomeRun(income, may, may.atEndOfMonth()));

    service.end(owner.getUuid(), family.getUuid(), income.getUuid());

    assertThat(runRepository.existsByRecurringIncomeUuidAndYearMonth(income.getUuid(), april))
        .isTrue();
    assertThat(runRepository.existsByRecurringIncomeUuidAndYearMonth(income.getUuid(), may))
        .isTrue();
  }

  @Test
  void categoryDeletionMovesSettingAndInvalidatesCacheAfterCommit() {
    final var income = createIncome();
    final Category defaultIncome =
        categoryRepository
            .getDefaultCategoryByFamily(family.getUuid(), CategoryType.INCOME)
            .orElseThrow();
    var familyUuid = family.getUuid();
    var deletedCategory = incomeCategory.getUuid();
    assertThat(categoryRepository.findAllByFamilyUuid(familyUuid))
        .extracting(Category::getUuid)
        .contains(deletedCategory);

    transactionTemplate.executeWithoutResult(
        tx -> {
          categoryService.deleteCategory(owner.getUuid(), familyUuid, deletedCategory.getValue());
          assertThat(categoryRepository.findAllByFamilyUuid(familyUuid))
              .extracting(Category::getUuid)
              .contains(deletedCategory);
        });

    assertThat(categoryRepository.findAllByFamilyUuid(familyUuid))
        .extracting(Category::getUuid)
        .doesNotContain(deletedCategory);
    var moved =
        repository.findActiveByFamilyUuidAndUuid(familyUuid, income.getUuid()).orElseThrow();
    assertThat(moved.getCategoryUuid()).isEqualTo(defaultIncome.getUuid());
    assertThat(moved.getStatus()).isEqualTo(RecurringIncomeStatus.ACTIVE);
    assertThat(moved.getEffectiveFrom()).isEqualTo(income.getEffectiveFrom());
    assertThat(moved.getDayOfMonth()).isEqualTo(income.getDayOfMonth());
    assertThat(moved.getAmount()).isEqualByComparingTo(income.getAmount());
    assertThat(moved.getName()).isEqualTo(income.getName());
  }

  @Test
  void createWaitingForFamilyLockRejectsCategoryDeletedBeforeItContinues()
      throws InterruptedException, ExecutionException, TimeoutException {
    try (var executor = Executors.newSingleThreadExecutor()) {
      CountDownLatch started = new CountDownLatch(1);
      Future<Throwable> pending =
          transactionTemplate.execute(
              tx -> {
                familyRepository.lockActiveByUuid(family.getUuid()).orElseThrow();
                var future =
                    executor.submit(
                        () -> {
                          started.countDown();
                          return catchThrowable(this::createIncome);
                        });
                try {
                  assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException error) {
                  Thread.currentThread().interrupt();
                  throw new IllegalStateException(error);
                }
                assertThatThrownBy(() -> future.get(250, TimeUnit.MILLISECONDS))
                    .isInstanceOf(TimeoutException.class);
                categoryService.deleteCategory(
                    owner.getUuid(), family.getUuid(), incomeCategory.getUuid().getValue());
                return future;
              });

      assertThat(pending.get(5, TimeUnit.SECONDS))
          .isInstanceOfSatisfying(
              BusinessException.class,
              error -> assertThat(error.getErrorCode()).isEqualTo(ErrorCode.CATEGORY_NOT_FOUND));
    }
  }

  private RecurringIncome createIncome() {
    var info =
        service.create(
            owner.getUuid(),
            family.getUuid(),
            new Settings(incomeCategory.getUuid(), "월세", AMOUNT, new RecurringIncomeSchedule(31)));
    return stored(CustomUuid.from(info.uuid()));
  }

  private RecurringIncome stored(CustomUuid uuid) {
    return repository.findActiveByFamilyUuidAndUuid(family.getUuid(), uuid).orElseThrow();
  }

  @TestConfiguration
  static class FixedClockConfig {

    @Bean
    @Primary
    Clock fixedClock() {
      return Clock.fixed(Instant.parse("2026-03-31T16:00:00Z"), ZoneOffset.UTC);
    }
  }
}
