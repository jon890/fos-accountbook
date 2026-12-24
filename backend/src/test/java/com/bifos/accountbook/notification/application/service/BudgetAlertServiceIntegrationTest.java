package com.bifos.accountbook.notification.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.bifos.accountbook.budgetitem.application.dto.BudgetItemRequest;
import com.bifos.accountbook.budgetitem.application.service.BudgetItemService;
import com.bifos.accountbook.category.application.dto.UpdateCategoryRequest;
import com.bifos.accountbook.category.application.service.CategoryService;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.expense.application.dto.CreateExpenseRequest;
import com.bifos.accountbook.expense.application.dto.UpdateExpenseRequest;
import com.bifos.accountbook.expense.application.service.ExpenseService;
import com.bifos.accountbook.family.application.dto.CreateFamilyRequest;
import com.bifos.accountbook.family.application.dto.FamilyResponse;
import com.bifos.accountbook.family.application.service.FamilyService;
import com.bifos.accountbook.family.domain.entity.FamilyMember;
import com.bifos.accountbook.family.domain.repository.FamilyMemberRepository;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.family.domain.value.FamilyMemberStatus;
import com.bifos.accountbook.notification.domain.entity.Notification;
import com.bifos.accountbook.notification.domain.repository.NotificationRepository;
import com.bifos.accountbook.shared.TestFixturesSupport;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import com.bifos.accountbook.user.domain.repository.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** BudgetAlertService 통합 테스트 실제 지출 생성을 통해 예산 알림이 정상적으로 생성되는지 검증합니다. */
@DisplayName("예산 알림 서비스 통합 테스트")
class BudgetAlertServiceIntegrationTest extends TestFixturesSupport {

  @Autowired private ExpenseService expenseService;

  @Autowired private FamilyService familyService;

  @Autowired private NotificationRepository notificationRepository;

  @Autowired private BudgetItemService budgetItemService;

  @Autowired private BudgetAlertService budgetAlertService;

  /**
   * 예산이 설정된 가족 + 기본 카테고리 생성 헬퍼 메서드
   *
   * @return {testUser, testFamily, testCategory}
   */
  private TestData createTestFamilyWithBudget() {
    User testUser = fixtures.getDefaultUser();

    CreateFamilyRequest familyRequest =
        CreateFamilyRequest.builder()
            .name("예산 알림 테스트 가족")
            .monthlyBudget(new BigDecimal("1000000.00")) // 월 예산 100만원
            .build();
    FamilyResponse testFamily = familyService.createFamily(testUser.getUuid(), familyRequest);

    // FamilyService는 기본 카테고리 10개를 자동 생성하므로 첫 번째 카테고리를 사용
    List<Category> categories =
        applicationContext
            .getBean(CategoryRepository.class)
            .findAllByFamilyUuid(CustomUuid.from(testFamily.getUuid()));
    Category testCategory = categories.getFirst();

    return new TestData(testUser, testFamily, testCategory);
  }

  @Test
  @DisplayName("예산의 50%를 초과하면 50% 알림이 생성된다")
  void shouldCreateNotification_When50PercentExceeded() {
    // Given: TestFixtures로 예산 설정된 가족 + 카테고리 생성
    TestData data = createTestFamilyWithBudget();

    // 예산의 50%를 초과하는 지출
    CreateExpenseRequest request =
        new CreateExpenseRequest(
            data.testCategory.getUuid().getValue(),
            new BigDecimal("550000.00"), // 55만원 (예산의 55%)
            "50% 초과 테스트 지출",
            LocalDateTime.now(),
            null,
            null,
            null,
            null);

    // When: 지출 생성
    expenseService.createExpense(
        data.testUser.getUuid(), CustomUuid.from(data.testFamily.getUuid()), request);

    // Then: TransactionalEventListener로 인해 트랜잭션 커밋 후 동기로 처리됨
    // 따라서 별도의 대기 없이 바로 확인 가능
    List<Notification> notifications =
        notificationRepository.findByFamily(CustomUuid.from(data.testFamily.getUuid()));

    assertThat(notifications).isNotEmpty();
    assertThat(notifications)
        .anyMatch(
            n ->
                n.getTitle().contains("50%") && n.getType().getCode().equals("BUDGET_50_EXCEEDED"));
  }

  @Test
  @DisplayName("예산의 80%를 초과하면 80% 알림이 생성된다")
  void shouldCreateNotification_When80PercentExceeded() {
    // Given: TestFixtures로 예산 설정된 가족 + 카테고리 생성
    TestData data = createTestFamilyWithBudget();

    CreateExpenseRequest request =
        new CreateExpenseRequest(
            data.testCategory.getUuid().getValue(),
            new BigDecimal("850000.00"), // 85만원 (예산의 85%)
            "80% 초과 테스트 지출",
            LocalDateTime.now(),
            null,
            null,
            null,
            null);

    // When: 지출 생성
    expenseService.createExpense(
        data.testUser.getUuid(), CustomUuid.from(data.testFamily.getUuid()), request);

    // Then: TransactionalEventListener로 인해 트랜잭션 커밋 후 동기로 처리됨
    List<Notification> notifications =
        notificationRepository.findByFamily(CustomUuid.from(data.testFamily.getUuid()));

    assertThat(notifications).isNotEmpty();
    assertThat(notifications)
        .anyMatch(
            n ->
                n.getTitle().contains("80%") && n.getType().getCode().equals("BUDGET_80_EXCEEDED"));
  }

  @Test
  @DisplayName("예산의 100%를 초과하면 100% 알림이 생성된다")
  void shouldCreateNotification_When100PercentExceeded() {
    // Given: TestFixtures로 예산 설정된 가족 + 카테고리 생성
    TestData data = createTestFamilyWithBudget();

    CreateExpenseRequest request =
        new CreateExpenseRequest(
            data.testCategory.getUuid().getValue(),
            new BigDecimal("1050000.00"), // 105만원 (예산의 105%)
            "100% 초과 테스트 지출",
            LocalDateTime.now(),
            null,
            null,
            null,
            null);

    // When: 지출 생성
    expenseService.createExpense(
        data.testUser.getUuid(), CustomUuid.from(data.testFamily.getUuid()), request);

    // Then: TransactionalEventListener로 인해 트랜잭션 커밋 후 동기로 처리됨
    List<Notification> notifications =
        notificationRepository.findByFamily(CustomUuid.from(data.testFamily.getUuid()));

    assertThat(notifications).isNotEmpty();
    assertThat(notifications)
        .anyMatch(
            n ->
                n.getTitle().contains("100%")
                    && n.getType().getCode().equals("BUDGET_100_EXCEEDED"));
  }

  @Test
  @DisplayName("같은 월에 동일한 타입의 알림은 중복 생성되지 않는다")
  void shouldNotCreateDuplicateNotification_InSameMonth() {
    // Given: TestFixtures로 예산 설정된 가족 + 카테고리 생성
    TestData data = createTestFamilyWithBudget();

    CreateExpenseRequest firstRequest =
        new CreateExpenseRequest(
            data.testCategory.getUuid().getValue(),
            new BigDecimal("550000.00"),
            "첫 번째 지출",
            LocalDateTime.now(),
            null,
            null,
            null,
            null);

    expenseService.createExpense(
        data.testUser.getUuid(), CustomUuid.from(data.testFamily.getUuid()), firstRequest);

    // When: 두 번째 지출 (여전히 50% 초과 구간)
    CreateExpenseRequest secondRequest =
        new CreateExpenseRequest(
            data.testCategory.getUuid().getValue(),
            new BigDecimal("50000.00"),
            "두 번째 지출",
            LocalDateTime.now(),
            null,
            null,
            null,
            null);

    expenseService.createExpense(
        data.testUser.getUuid(), CustomUuid.from(data.testFamily.getUuid()), secondRequest);

    // Then: TransactionalEventListener로 인해 트랜잭션 커밋 후 동기로 처리됨
    // 해당 사용자에게 50% 알림은 여전히 1개만 존재해야 함 (중복 생성되지 않음)
    List<Notification> notifications =
        notificationRepository.findByFamilyAndUser(
            CustomUuid.from(data.testFamily.getUuid()), data.testUser.getUuid());

    long count50 =
        notifications.stream()
            .filter(n -> n.getType().getCode().equals("BUDGET_50_EXCEEDED"))
            .count();

    assertThat(count50).isEqualTo(1);
  }

  @Test
  @DisplayName("가족의 모든 활성 구성원에게 각각 알림이 생성된다")
  void shouldCreateNotificationForEachFamilyMember() {
    // Given: TestFixtures로 예산 설정된 가족 + 카테고리 생성
    TestData data = createTestFamilyWithBudget();

    // 다른 사용자 생성 및 가족에 추가
    User otherUser =
        applicationContext
            .getBean(UserRepository.class)
            .save(fixtures.users.user().email("other@test.com").name("다른 사용자").build());

    FamilyMember otherMember =
        FamilyMember.builder()
            .uuid(CustomUuid.generate())
            .familyUuid(CustomUuid.from(data.testFamily.getUuid()))
            .userUuid(otherUser.getUuid())
            .status(FamilyMemberStatus.ACTIVE)
            .build();
    applicationContext.getBean(FamilyMemberRepository.class).save(otherMember);

    // When: 예산 초과 지출 생성
    CreateExpenseRequest request =
        new CreateExpenseRequest(
            data.testCategory.getUuid().getValue(),
            new BigDecimal("550000.00"),
            "50% 초과 테스트 지출",
            LocalDateTime.now(),
            null,
            null,
            null,
            null);

    expenseService.createExpense(
        data.testUser.getUuid(), CustomUuid.from(data.testFamily.getUuid()), request);

    // Then: TransactionalEventListener로 인해 트랜잭션 커밋 후 동기로 처리됨
    // 각 구성원별로 알림이 생성되어야 함
    // 첫 번째 사용자의 알림
    List<Notification> user1Notifications =
        notificationRepository.findByFamilyAndUser(
            CustomUuid.from(data.testFamily.getUuid()), data.testUser.getUuid());

    // 두 번째 사용자의 알림
    List<Notification> user2Notifications =
        notificationRepository.findByFamilyAndUser(
            CustomUuid.from(data.testFamily.getUuid()), otherUser.getUuid());

    assertThat(user1Notifications).isNotEmpty();
    assertThat(user2Notifications).isNotEmpty();
    assertThat(user1Notifications)
        .anyMatch(
            n ->
                n.getType().getCode().equals("BUDGET_50_EXCEEDED")
                    && n.getUserUuid().equals(data.testUser.getUuid()));
    assertThat(user2Notifications)
        .anyMatch(
            n ->
                n.getType().getCode().equals("BUDGET_50_EXCEEDED")
                    && n.getUserUuid().equals(otherUser.getUuid()));
  }

  @Test
  @DisplayName("예산이 설정되지 않은 가족은 알림이 생성되지 않는다")
  void shouldNotCreateNotification_WhenBudgetNotSet() {
    // Given: TestFixtures로 사용자 생성 + 예산 미설정 가족 생성
    User testUser = fixtures.getDefaultUser();

    CreateFamilyRequest familyRequest = CreateFamilyRequest.builder().name("예산 미설정 가족").build();
    FamilyResponse noBudgetFamily = familyService.createFamily(testUser.getUuid(), familyRequest);

    List<Category> categories =
        applicationContext
            .getBean(CategoryRepository.class)
            .findAllByFamilyUuid(CustomUuid.from(noBudgetFamily.getUuid()));
    Category category = categories.getFirst();

    // When: 지출 생성
    CreateExpenseRequest request =
        new CreateExpenseRequest(
            category.getUuid().getValue(),
            new BigDecimal("999999.00"), // 아무리 큰 금액이어도
            "예산 미설정 가족 지출",
            LocalDateTime.now(),
            null,
            null,
            null,
            null);

    expenseService.createExpense(
        testUser.getUuid(), CustomUuid.from(noBudgetFamily.getUuid()), request);

    // Then: TransactionalEventListener로 인해 트랜잭션 커밋 후 동기로 처리됨
    // 예산이 설정되지 않은 가족은 알림이 생성되지 않아야 함
    List<Notification> notifications =
        notificationRepository.findByFamily(CustomUuid.from(noBudgetFamily.getUuid()));

    assertThat(notifications).isEmpty();
  }

  @Test
  @DisplayName("예산 항목 카테고리의 지출도 예산 알림 기준 금액에 들어간다")
  void shouldCreateNotification_WhenOnlyBudgetItemCategoryExpense() {
    // Given: 월 예산 100만원, 카테고리를 예산 항목에 넣는다
    TestData data = createTestFamilyWithBudget();
    CustomUuid familyUuid = CustomUuid.from(data.testFamily.getUuid());
    budgetItemService.createBudgetItem(
        data.testUser.getUuid(),
        familyUuid,
        new BudgetItemRequest(
            "용돈", new BigDecimal("400000"), List.of(data.testCategory.getUuid().getValue())));

    // When: 그 카테고리에 예산의 90% 지출
    expenseService.createExpense(
        data.testUser.getUuid(),
        familyUuid,
        new CreateExpenseRequest(
            data.testCategory.getUuid().getValue(),
            new BigDecimal("900000.00"),
            "항목 카테고리 지출",
            LocalDateTime.now(),
            null,
            null,
            null,
            null));
    budgetAlertService.checkAndCreateBudgetAlert(familyUuid, LocalDateTime.now());

    // Then: 예산 합계에 항목 지출이 들어가므로 90% 알림이 생긴다
    assertThat(notificationRepository.findByFamily(familyUuid))
        .anyMatch(n -> n.getType().getCode().equals("BUDGET_80_EXCEEDED"));
  }

  @Test
  @DisplayName("반복 지출이 만든 지출은 예산 알림 기준 금액에 들어가지 않는다")
  void shouldNotCreateNotification_WhenOnlyRecurringExpense() {
    // Given: 월 예산 100만원 가족에 반복 지출이 만든 90만원 지출
    TestData data = createTestFamilyWithBudget();
    CustomUuid familyUuid = CustomUuid.from(data.testFamily.getUuid());
    var family =
        applicationContext.getBean(FamilyRepository.class).findByUuid(familyUuid).orElseThrow();
    fixtures
        .expenses
        .expense(family, data.testCategory)
        .user(data.testUser)
        .amount(new BigDecimal("900000.00"))
        .date(LocalDateTime.now())
        .recurringExpenseUuid(CustomUuid.generate().getValue())
        .build();

    // When
    budgetAlertService.checkAndCreateBudgetAlert(familyUuid, LocalDateTime.now());

    // Then: 예산 합계가 0 이므로 알림이 없다
    assertThat(notificationRepository.findByFamily(familyUuid)).isEmpty();
  }

  @Test
  @DisplayName("여러 단계를 순차적으로 초과하면 각 단계의 알림이 생성된다")
  void shouldCreateMultipleNotifications_WhenExceedingMultipleThresholds() {
    // Given: TestFixtures로 예산 설정된 가족 + 카테고리 생성
    TestData data = createTestFamilyWithBudget();

    // Given & When: 50% 초과
    CreateExpenseRequest request1 =
        new CreateExpenseRequest(
            data.testCategory.getUuid().getValue(),
            new BigDecimal("550000.00"),
            "50% 초과",
            LocalDateTime.now(),
            null,
            null,
            null,
            null);
    expenseService.createExpense(
        data.testUser.getUuid(), CustomUuid.from(data.testFamily.getUuid()), request1);

    // 50% 알림 생성 확인
    List<Notification> notificationsAfter50 =
        notificationRepository.findByFamily(CustomUuid.from(data.testFamily.getUuid()));
    assertThat(notificationsAfter50).hasSize(1);

    // When: 추가 지출로 80% 초과
    CreateExpenseRequest request2 =
        new CreateExpenseRequest(
            data.testCategory.getUuid().getValue(),
            new BigDecimal("300000.00"),
            "80% 초과",
            LocalDateTime.now(),
            null,
            null,
            null,
            null);
    expenseService.createExpense(
        data.testUser.getUuid(), CustomUuid.from(data.testFamily.getUuid()), request2);

    // 80% 알림 생성 확인
    List<Notification> notificationsAfter80 =
        notificationRepository.findByFamily(CustomUuid.from(data.testFamily.getUuid()));
    assertThat(notificationsAfter80).hasSize(2);

    // When: 추가 지출로 100% 초과
    CreateExpenseRequest request3 =
        new CreateExpenseRequest(
            data.testCategory.getUuid().getValue(),
            new BigDecimal("200000.00"),
            "100% 초과",
            LocalDateTime.now(),
            null,
            null,
            null,
            null);
    expenseService.createExpense(
        data.testUser.getUuid(), CustomUuid.from(data.testFamily.getUuid()), request3);

    // Then: TransactionalEventListener로 인해 트랜잭션 커밋 후 동기로 처리됨
    // 3개의 알림이 모두 생성되어야 함
    List<Notification> notifications =
        notificationRepository.findByFamily(CustomUuid.from(data.testFamily.getUuid()));

    assertThat(notifications).hasSize(3);
    assertThat(notifications).anyMatch(n -> n.getType().getCode().equals("BUDGET_50_EXCEEDED"));
    assertThat(notifications).anyMatch(n -> n.getType().getCode().equals("BUDGET_80_EXCEEDED"));
    assertThat(notifications).anyMatch(n -> n.getType().getCode().equals("BUDGET_100_EXCEEDED"));
  }

  // 헬퍼 레코드
  private record TestData(User testUser, FamilyResponse testFamily, Category testCategory) {}

  @Test
  @DisplayName("예산을 0.01% 보다 적게 넘겨도 100% 초과 알림이 생성된다")
  void shouldCreate100Notification_WhenExceededByTinyAmount() {
    // Given: 월 예산 100만원
    TestData data = createTestFamilyWithBudget();

    // When: 예산을 10원 넘긴다 (100.001%)
    createExpense(data, "1000010", LocalDateTime.of(2026, 3, 10, 12, 0), null);

    // Then
    assertThat(alertCodes(data)).containsExactly("BUDGET_100_EXCEEDED");
  }

  @Test
  @DisplayName("예산을 정확히 다 쓰면 100% 초과 알림이 아니라 80% 초과 알림이 생성된다")
  void shouldCreate80Notification_WhenExactlySpent() {
    TestData data = createTestFamilyWithBudget();

    createExpense(data, "1000000", LocalDateTime.of(2026, 3, 10, 12, 0), null);

    assertThat(alertCodes(data)).containsExactly("BUDGET_80_EXCEEDED");
  }

  @Test
  @DisplayName("말일 23:59:59 뒤 밀리초 지출은 그 달 알림에 들어가고 다음 달 0시 지출은 들어가지 않는다")
  void shouldCountLastSecondOfMonth() {
    // Given: 다음 달 첫 순간의 지출은 3월 합계에 들어가지 않는다
    TestData data = createTestFamilyWithBudget();
    createExpense(data, "400000", LocalDateTime.of(2026, 4, 1, 0, 0), null);

    // When: 3월 마지막 순간에 예산의 55% 를 쓴다
    createExpense(data, "550000", LocalDateTime.of(2026, 3, 31, 23, 59, 59, 500_000_000), null);

    // Then
    assertThat(notificationRepository.findByFamily(familyUuid(data)))
        .singleElement()
        .satisfies(
            alert -> {
              assertThat(alert.getType().getCode()).isEqualTo("BUDGET_50_EXCEEDED");
              assertThat(alert.getYearMonth()).isEqualTo("2026-03");
            });
  }

  @Test
  @DisplayName("지출 날짜만 다른 달로 옮겨 그 달 예산을 넘기면 알림이 생성된다")
  void shouldCreateNotification_WhenOnlyDateChanged() {
    // Given: 3월과 4월에 각각 40% 를 쓴다
    TestData data = createTestFamilyWithBudget();
    createExpense(data, "400000", LocalDateTime.of(2026, 3, 10, 12, 0), null);
    String moved = createExpense(data, "400000", LocalDateTime.of(2026, 4, 10, 12, 0), null);
    assertThat(alertCodes(data)).isEmpty();

    // When: 4월 지출을 3월로 옮긴다
    updateExpense(
        data,
        moved,
        new UpdateExpenseRequest(
            null, null, null, LocalDateTime.of(2026, 3, 11, 12, 0), null, null, null, null, null));

    // Then: 3월이 80% 가 된다. 80% 를 넘지는 않아 50% 초과 알림이다
    assertThat(alertCodes(data)).containsExactly("BUDGET_50_EXCEEDED");
  }

  @Test
  @DisplayName("지출의 예산 제외를 풀어 예산을 넘기면 알림이 생성된다")
  void shouldCreateNotification_WhenExclusionRemoved() {
    TestData data = createTestFamilyWithBudget();
    String excluded = createExpense(data, "900000", LocalDateTime.of(2026, 3, 10, 12, 0), true);
    assertThat(alertCodes(data)).isEmpty();

    updateExpense(
        data,
        excluded,
        new UpdateExpenseRequest(null, null, null, null, false, null, null, null, null));

    assertThat(alertCodes(data)).containsExactly("BUDGET_80_EXCEEDED");
  }

  @Test
  @DisplayName("예산 제외 카테고리의 지출을 예산 대상 카테고리로 옮겨 예산을 넘기면 알림이 생성된다")
  void shouldCreateNotification_WhenMovedToBudgetCategory() {
    // Given: 예산 제외 카테고리에 90% 를 쓴다
    TestData data = createTestFamilyWithBudget();
    Category excludedCategory =
        applicationContext
            .getBean(CategoryRepository.class)
            .findAllByFamilyUuid(familyUuid(data))
            .get(1);
    applicationContext
        .getBean(CategoryService.class)
        .updateCategory(
            data.testUser.getUuid(),
            familyUuid(data),
            excludedCategory.getUuid().getValue(),
            new UpdateCategoryRequest(null, null, null, true));
    String expenseUuid =
        expenseService
            .createExpense(
                data.testUser.getUuid(),
                familyUuid(data),
                new CreateExpenseRequest(
                    excludedCategory.getUuid().getValue(),
                    new BigDecimal("900000"),
                    "보험",
                    LocalDateTime.of(2026, 3, 10, 12, 0),
                    null,
                    null,
                    null,
                    null))
            .getUuid();
    assertThat(alertCodes(data)).isEmpty();

    // When
    updateExpense(
        data,
        expenseUuid,
        new UpdateExpenseRequest(
            data.testCategory.getUuid().getValue(),
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null));

    // Then
    assertThat(alertCodes(data)).containsExactly("BUDGET_80_EXCEEDED");
  }

  @Test
  @DisplayName("여러 요청이 동시에 예산 알림을 검사해도 구성원에게 같은 알림은 하나만 생성된다")
  void shouldCreateSingleNotification_WhenCheckedConcurrently() throws Exception {
    // Given: 예산의 90% 를 쓴 가족. 알림은 아직 없다
    TestData data = createTestFamilyWithBudget();
    LocalDateTime date = LocalDateTime.of(2026, 3, 10, 12, 0);
    var family =
        applicationContext
            .getBean(FamilyRepository.class)
            .findByUuid(familyUuid(data))
            .orElseThrow();
    fixtures
        .expenses
        .expense(family, data.testCategory)
        .user(data.testUser)
        .amount(new BigDecimal("900000"))
        .date(date)
        .build();

    // When
    int requests = 6;
    CyclicBarrier start = new CyclicBarrier(requests);
    Callable<Void> check =
        () -> {
          start.await();
          budgetAlertService.checkAndCreateBudgetAlert(familyUuid(data), date);
          return null;
        };
    try (ExecutorService executor = Executors.newFixedThreadPool(requests)) {
      List<Future<Void>> results =
          IntStream.range(0, requests).mapToObj(i -> executor.submit(check)).toList();
      for (Future<Void> result : results) {
        result.get();
      }
    }

    // Then
    assertThat(alertCodes(data)).containsExactly("BUDGET_80_EXCEEDED");
  }

  @Test
  @DisplayName("예산을 넘긴 달의 지출에 환급을 적어 85% 가 되어도 80% 초과 알림이 오지 않는다")
  void shouldNotCreateNotification_WhenRefundIncreased() {
    TestData data = createTestFamilyWithBudget();
    String expense = createExpense(data, "1050000", LocalDateTime.of(2026, 3, 10, 12, 0), null);
    assertThat(alertCodes(data)).containsExactly("BUDGET_100_EXCEEDED");

    updateExpense(data, expense, refund("200000"));

    assertThat(alertCodes(data)).containsExactly("BUDGET_100_EXCEEDED");
  }

  @Test
  @DisplayName("환급을 늘리면서 거래 시각을 12시에서 0시로 보내도 알림이 오지 않는다")
  void shouldNotCreateNotification_WhenRefundIncreasedWithTimeReset() {
    TestData data = createTestFamilyWithBudget();
    String expense = createExpense(data, "1050000", LocalDateTime.of(2026, 3, 10, 12, 0), null);

    updateExpense(
        data,
        expense,
        UpdateExpenseRequest.builder()
            .amount(new BigDecimal("1050000"))
            .date(LocalDateTime.of(2026, 3, 10, 0, 0))
            .excludeFromBudget(false)
            .categoryUuid(data.testCategory.getUuid().getValue())
            .refundAmount(new BigDecimal("200000"))
            .build());

    assertThat(alertCodes(data)).containsExactly("BUDGET_100_EXCEEDED");
  }

  @Test
  @DisplayName("환급이 있는 지출을 등록하면 실부담액으로 예산을 검사한다")
  void shouldUseNetAmount_WhenCreatedWithRefund() {
    TestData data = createTestFamilyWithBudget();

    expenseService.createExpense(
        data.testUser.getUuid(),
        familyUuid(data),
        CreateExpenseRequest.builder()
            .categoryUuid(data.testCategory.getUuid().getValue())
            .amount(new BigDecimal("1050000"))
            .date(LocalDateTime.of(2026, 3, 10, 12, 0))
            .refundAmount(new BigDecimal("450000"))
            .build());

    assertThat(alertCodes(data)).containsExactly("BUDGET_50_EXCEEDED");
  }

  @Test
  @DisplayName("환급액을 줄여 예산을 넘기면 같은 달 같은 단계의 알림을 받은 적이 없는 구성원에게만 알림이 온다")
  void shouldNotifyOnlyMembersWithoutAlert_WhenRefundDecreased() {
    // Given: 예산을 넘겨 알림을 받은 뒤 환급으로 60% 가 됐고, 그 뒤에 구성원이 들어왔다
    TestData data = createTestFamilyWithBudget();
    String expense = createExpense(data, "1050000", LocalDateTime.of(2026, 3, 10, 12, 0), null);
    updateExpense(data, expense, refund("450000"));
    User newMember =
        applicationContext
            .getBean(UserRepository.class)
            .save(fixtures.users.user().email("refund@test.com").name("새 구성원").build());
    applicationContext
        .getBean(FamilyMemberRepository.class)
        .save(
            FamilyMember.builder()
                .uuid(CustomUuid.generate())
                .familyUuid(familyUuid(data))
                .userUuid(newMember.getUuid())
                .status(FamilyMemberStatus.ACTIVE)
                .build());

    // When: 환급을 지워 다시 예산을 넘긴다
    updateExpense(data, expense, refund("0"));

    // Then
    assertThat(memberAlertCodes(data, data.testUser)).containsExactly("BUDGET_100_EXCEEDED");
    assertThat(memberAlertCodes(data, newMember)).containsExactly("BUDGET_100_EXCEEDED");
  }

  @Test
  @DisplayName("환급액을 줄여 처음으로 한도를 넘으면 알림이 생성된다")
  void shouldCreateNotification_WhenRefundDecreasedFirstTime() {
    // Given: 실부담액이 예산의 40% 라 알림이 없다
    TestData data = createTestFamilyWithBudget();
    String expense =
        expenseService
            .createExpense(
                data.testUser.getUuid(),
                familyUuid(data),
                CreateExpenseRequest.builder()
                    .categoryUuid(data.testCategory.getUuid().getValue())
                    .amount(new BigDecimal("900000"))
                    .date(LocalDateTime.of(2026, 3, 10, 12, 0))
                    .refundAmount(new BigDecimal("500000"))
                    .build())
            .getUuid();
    assertThat(alertCodes(data)).isEmpty();

    updateExpense(data, expense, refund("50000"));

    assertThat(alertCodes(data)).containsExactly("BUDGET_80_EXCEEDED");
  }

  private static UpdateExpenseRequest refund(String refundAmount) {
    return UpdateExpenseRequest.builder().refundAmount(new BigDecimal(refundAmount)).build();
  }

  private List<String> memberAlertCodes(TestData data, User user) {
    return notificationRepository.findByFamilyAndUser(familyUuid(data), user.getUuid()).stream()
        .map(notification -> notification.getType().getCode())
        .toList();
  }

  private static CustomUuid familyUuid(TestData data) {
    return CustomUuid.from(data.testFamily.getUuid());
  }

  private String createExpense(
      TestData data, String amount, LocalDateTime date, Boolean excludeFromBudget) {
    return expenseService
        .createExpense(
            data.testUser.getUuid(),
            familyUuid(data),
            new CreateExpenseRequest(
                data.testCategory.getUuid().getValue(),
                new BigDecimal(amount),
                "지출",
                date,
                excludeFromBudget,
                null,
                null,
                null))
        .getUuid();
  }

  private void updateExpense(TestData data, String expenseUuid, UpdateExpenseRequest request) {
    expenseService.updateExpense(
        data.testUser.getUuid(), familyUuid(data), CustomUuid.from(expenseUuid), request);
  }

  private List<String> alertCodes(TestData data) {
    return notificationRepository.findByFamily(familyUuid(data)).stream()
        .map(notification -> notification.getType().getCode())
        .toList();
  }
}
