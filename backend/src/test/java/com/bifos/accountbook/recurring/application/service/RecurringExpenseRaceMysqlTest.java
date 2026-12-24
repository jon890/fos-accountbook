package com.bifos.accountbook.recurring.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.recurring.domain.entity.RecurringExpense;
import com.bifos.accountbook.recurring.domain.repository.RecurringExpenseRepository;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 같은 시나리오를 실제 MySQL 의 기본 격리 수준(REPEATABLE READ)에서 보고, H2 스키마에 없는 월별 유일 키의 충돌도 본다.
 *
 * <p>backend/scripts/check-migrations-mysql.sh 가 실행한다.
 */
@Tag("mysql")
@EnabledIfSystemProperty(named = "accountbook.mysql.url", matches = ".+")
@SpringBootTest
@DisplayName("반복 지출 확인과 자동 기록의 MySQL 경합")
class RecurringExpenseRaceMysqlTest extends RecurringExpenseRaceScenarios {

  @Autowired private RecurringExpenseRecorder recorder;
  @Autowired private RecurringExpenseRepository repository;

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

  @AfterEach
  void tearDown() {
    for (String table :
        new String[] {"notifications", "expense_revisions", "expenses", "recurring_expenses"}) {
      jdbcTemplate.update("DELETE FROM " + table + " WHERE family_uuid = ?", familyUuid.getValue());
    }
  }

  @Test
  @DisplayName("같은 달의 지출이 이미 있어 유일 키가 충돌하면 RECURRING_EXPENSE_ALREADY_RECORDED 로 바꾼다")
  void convertsUniqueKeyViolation() {
    CustomUuid uuid = register(RecurringExpenseRecordMode.CONFIRM);
    record(uuid);

    assertRecorded(catchThrowable(() -> record(uuid)));
    assertThat(expenseCount(uuid)).isEqualTo(1);
  }

  private void record(CustomUuid uuid) {
    transactionTemplate.executeWithoutResult(
        tx -> {
          Family family = familyRepository.lockActiveByUuid(familyUuid).orElseThrow();
          RecurringExpense setting = repository.findActiveByUuid(uuid).orElseThrow();
          recorder.record(
              family,
              setting,
              YearMonth.of(2026, 5),
              ownerUuid,
              BigDecimal.TEN,
              LocalDate.of(2026, 5, 15));
        });
  }
}
