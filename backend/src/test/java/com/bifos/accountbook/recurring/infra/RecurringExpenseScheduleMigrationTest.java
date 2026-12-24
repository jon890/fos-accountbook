package com.bifos.accountbook.recurring.infra;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** 납부 주기 칸을 더하는 마이그레이션이 이미 있는 설정을 바꾸지 않는지 본다. */
@DisplayName("납부 주기 칸 마이그레이션")
class RecurringExpenseScheduleMigrationTest {

  private static final String EXISTING =
      "SELECT uuid, amount, day_of_month, created_at, updated_at FROM recurring_expenses"
          + " ORDER BY id";

  @Test
  @DisplayName("기존 설정은 금액, 납부일, 수정 시각이 그대로이고 매달 자동 기록에 적용 시작일이 없다")
  void keepsExistingRows() {
    DriverManagerDataSource dataSource =
        new DriverManagerDataSource(
            "jdbc:h2:mem:recurring-schedule-migration;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
    JdbcTemplate jdbc = new JdbcTemplate(dataSource);
    // H2 가 앞선 마이그레이션의 MySQL 문법을 모두 읽지 못해 필요한 칸만 직접 만든다
    jdbc.execute(
        "CREATE TABLE recurring_expenses (id BIGINT AUTO_INCREMENT PRIMARY KEY,"
            + " uuid VARCHAR(36) NOT NULL, amount DECIMAL(12, 2) NOT NULL,"
            + " day_of_month TINYINT NOT NULL, created_at DATETIME(3) NOT NULL,"
            + " updated_at DATETIME(3) NOT NULL"
            + " DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3))");
    jdbc.update(
        "INSERT INTO recurring_expenses (uuid, amount, day_of_month, created_at, updated_at)"
            + " VALUES ('a', 50000.00, 15, '2026-11-10 14:31:00.123', '2026-11-11 09:00:00.456'),"
            + " ('b', 17000.50, 28, '2026-12-03 08:00:00', '2026-12-03 08:00:00')");
    final List<Map<String, Object>> existing = jdbc.queryForList(EXISTING);

    Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .baselineOnMigrate(true)
        .baselineVersion("20261225.1400")
        .target("20261225.1500")
        .load()
        .migrate();

    assertThat(jdbc.queryForList(EXISTING)).isEqualTo(existing);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM recurring_expenses WHERE pay_months = 4095"
                    + " AND record_mode = 'AUTO' AND schedule_day IS NULL"
                    + " AND effective_from IS NULL AND due_notified_month IS NULL"
                    + " AND due_notified_on IS NULL",
                Integer.class))
        .isEqualTo(2);
  }
}
