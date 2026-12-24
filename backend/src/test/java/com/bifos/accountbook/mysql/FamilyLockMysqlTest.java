package com.bifos.accountbook.mysql;

import static org.assertj.core.api.Assertions.assertThat;

import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.expense.application.dto.CreateExpenseRequest;
import com.bifos.accountbook.expense.application.service.ExpenseService;
import com.bifos.accountbook.family.application.dto.CreateFamilyRequest;
import com.bifos.accountbook.family.application.service.FamilyService;
import com.bifos.accountbook.family.domain.repository.FamilyMemberRepository;
import com.bifos.accountbook.invitation.application.dto.CreateInvitationRequest;
import com.bifos.accountbook.invitation.application.service.InvitationService;
import com.bifos.accountbook.notification.domain.repository.NotificationRepository;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import com.bifos.accountbook.user.domain.repository.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 초대 수락과 예산 알림의 잠금을 실제 MySQL 의 기본 격리 수준(REPEATABLE READ)에서 본다. 잠금을 기다린 쪽이 스냅샷이 아니라 커밋된 값을 읽어야 한다.
 *
 * <p>backend/scripts/check-migrations-mysql.sh 가 실행한다.
 */
@Tag("mysql")
@EnabledIfSystemProperty(named = "accountbook.mysql.url", matches = ".+")
@SpringBootTest
@DisplayName("초대 수락과 예산 알림 MySQL 경합")
class FamilyLockMysqlTest {

  /** 지출 저장 하나가 알림 검사까지 연결을 둘 쓰므로 연결 풀 크기의 절반보다 작게 둔다. */
  private static final int THREADS = 4;

  @DynamicPropertySource
  static void mysql(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", () -> System.getProperty("accountbook.mysql.url"));
    registry.add(
        "spring.datasource.username", () -> System.getProperty("accountbook.mysql.username"));
    registry.add(
        "spring.datasource.password", () -> System.getProperty("accountbook.mysql.password"));
    registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
    registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    // 테스트의 application.yml 이 main 의 것을 가려, 운영 이름 규칙(이름 그대로)을 다시 준다
    registry.add(
        "spring.jpa.hibernate.naming.physical-strategy",
        () -> "org.hibernate.boot.model.naming.PhysicalNamingStrategyStandardImpl");
    registry.add("spring.flyway.enabled", () -> "false");
  }

  @Autowired private UserRepository userRepository;
  @Autowired private FamilyService familyService;
  @Autowired private FamilyMemberRepository familyMemberRepository;
  @Autowired private CategoryRepository categoryRepository;
  @Autowired private ExpenseService expenseService;
  @Autowired private InvitationService invitationService;
  @Autowired private NotificationRepository notificationRepository;
  @Autowired private JdbcTemplate jdbcTemplate;

  private final ExecutorService executor = Executors.newFixedThreadPool(THREADS);
  private CustomUuid ownerUuid;
  private CustomUuid familyUuid;

  @BeforeEach
  void setUp() {
    ownerUuid = newUser();
    familyUuid =
        CustomUuid.from(
            familyService
                .createFamily(
                    ownerUuid,
                    CreateFamilyRequest.builder()
                        .name("경합 가족")
                        .monthlyBudget(new BigDecimal("1000000"))
                        .build())
                .getUuid());
  }

  @AfterEach
  void tearDown() {
    executor.shutdownNow();
    String family = familyUuid.getValue();
    jdbcTemplate.update("DELETE FROM notifications WHERE family_uuid = ?", family);
    jdbcTemplate.update("DELETE FROM expense_revisions WHERE family_uuid = ?", family);
    jdbcTemplate.update("DELETE FROM expenses WHERE family_uuid = ?", family);
    jdbcTemplate.update("DELETE FROM invitations WHERE family_uuid = ?", family);
  }

  @RepeatedTest(5)
  @DisplayName("한 초대 링크를 여러 사람이 동시에 수락하면 한 사람만 구성원이 되고 나머지는 I004 다")
  void onlyOneJoinsWithSameInvitation() throws Exception {
    String token =
        invitationService
            .createInvitation(ownerUuid, familyUuid, new CreateInvitationRequest(72))
            .getToken();
    List<CustomUuid> guests = new ArrayList<>();
    List<Callable<Void>> accepts = new ArrayList<>();
    for (int i = 0; i < THREADS; i++) {
      CustomUuid guest = newUser();
      guests.add(guest);
      accepts.add(
          () -> {
            invitationService.acceptInvitation(guest, token);
            return null;
          });
    }

    List<Throwable> failures = runTogether(accepts);

    assertThat(guests)
        .filteredOn(
            guest -> familyMemberRepository.existsActiveByFamilyUuidAndUserUuid(familyUuid, guest))
        .hasSize(1);
    assertThat(failures)
        .hasSize(THREADS - 1)
        .allSatisfy(
            failure ->
                assertThat(failure)
                    .isInstanceOfSatisfying(
                        BusinessException.class,
                        e ->
                            assertThat(e.getErrorCode())
                                .isEqualTo(ErrorCode.INVALID_INVITATION_TOKEN)));
  }

  @RepeatedTest(5)
  @DisplayName("예산을 넘기는 지출 여러 건이 동시에 저장돼도 같은 단계 알림은 하나만 생긴다")
  void budgetAlertIsNotDuplicated() throws Exception {
    Category category =
        categoryRepository.save(
            Category.builder().familyUuid(familyUuid).name("외식-" + UUID.randomUUID()).build());
    List<Callable<Void>> creates = new ArrayList<>();
    for (int i = 0; i < THREADS; i++) {
      creates.add(
          () -> {
            expenseService.createExpense(
                ownerUuid,
                familyUuid,
                new CreateExpenseRequest(
                    category.getUuid().getValue(),
                    new BigDecimal("1100000"),
                    "경합",
                    LocalDateTime.of(2026, 11, 5, 12, 0),
                    null,
                    null,
                    null,
                    null));
            return null;
          });
    }

    assertThat(runTogether(creates)).isEmpty();

    assertThat(notificationRepository.findByFamily(familyUuid))
        .extracting(notification -> notification.getType().getCode())
        .containsExactly("BUDGET_100_EXCEEDED");
  }

  /** 한꺼번에 시작해 모두 끝날 때까지 기다리고, 실패한 작업의 예외를 돌려준다. */
  private List<Throwable> runTogether(List<Callable<Void>> tasks) throws Exception {
    CyclicBarrier start = new CyclicBarrier(tasks.size());
    List<Future<Void>> futures = new ArrayList<>();
    for (Callable<Void> task : tasks) {
      futures.add(
          executor.submit(
              () -> {
                start.await(10, TimeUnit.SECONDS);
                return task.call();
              }));
    }
    List<Throwable> failures = new ArrayList<>();
    for (Future<Void> future : futures) {
      try {
        future.get(30, TimeUnit.SECONDS);
      } catch (ExecutionException e) {
        failures.add(e.getCause());
      }
    }
    return failures;
  }

  private CustomUuid newUser() {
    String unique = UUID.randomUUID().toString();
    return userRepository
        .save(
            User.builder()
                .name("경합")
                .email(unique + "@example.com")
                .provider("google")
                .providerId(unique)
                .build())
        .getUuid();
  }
}
