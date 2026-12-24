package com.bifos.accountbook.expense.infra;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** 환급 칸을 더하는 마이그레이션이 이미 있는 지출과 이력을 바꾸지 않는지 본다. */
@DisplayName("환급 칸 마이그레이션")
class ExpenseRefundMigrationTest {

  private static final String EXISTING_EXPENSES =
      "SELECT uuid, amount, date, created_at, updated_at FROM expenses ORDER BY id";
  private static final String EXISTING_REVISIONS =
      "SELECT expense_uuid, amount, date, changed_at FROM expense_revisions ORDER BY id";

  @Test
  @DisplayName("기존 지출과 이력은 금액, 날짜, 수정 시각이 그대로이고 환급이 없는 것으로 읽힌다")
  void keepsExistingRows() {
    DriverManagerDataSource dataSource =
        new DriverManagerDataSource(
            "jdbc:h2:mem:expense-refund-migration;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
    JdbcTemplate jdbc = new JdbcTemplate(dataSource);
    // H2 가 앞선 마이그레이션의 MySQL 문법을 모두 읽지 못해 필요한 칸만 직접 만든다
    jdbc.execute(
        "CREATE TABLE expenses (id BIGINT AUTO_INCREMENT PRIMARY KEY, uuid VARCHAR(36) NOT NULL,"
            + " amount DECIMAL(12, 2) NOT NULL, date DATETIME(3) NOT NULL,"
            + " created_at DATETIME(3) NOT NULL, updated_at DATETIME(3) NOT NULL"
            + " DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3))");
    jdbc.execute(
        "CREATE TABLE expense_revisions (id BIGINT AUTO_INCREMENT PRIMARY KEY,"
            + " expense_uuid VARCHAR(36) NOT NULL, amount DECIMAL(15, 2) NOT NULL,"
            + " date DATETIME(3) NOT NULL, changed_at DATETIME(3) NOT NULL)");
    jdbc.update(
        "INSERT INTO expenses (uuid, amount, date, created_at, updated_at) VALUES"
            + " ('a', 69200.00, '2026-11-10 14:30:00', '2026-11-10 14:31:00.123',"
            + " '2026-11-11 09:00:00.456'),"
            + " ('b', 1234.50, '2026-12-03 00:00:00', '2026-12-03 08:00:00', '2026-12-03 08:00:00')");
    jdbc.update(
        "INSERT INTO expense_revisions (expense_uuid, amount, date, changed_at) VALUES"
            + " ('a', 70000.00, '2026-11-10 14:30:00', '2026-11-11 09:00:00.456')");
    final List<Map<String, Object>> expenses = jdbc.queryForList(EXISTING_EXPENSES);
    final List<Map<String, Object>> revisions = jdbc.queryForList(EXISTING_REVISIONS);

    Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .baselineOnMigrate(true)
        .baselineVersion("20261202.1300")
        .target("20261225.1200")
        .load()
        .migrate();

    assertThat(jdbc.queryForList(EXISTING_EXPENSES)).isEqualTo(expenses);
    assertThat(jdbc.queryForList(EXISTING_REVISIONS)).isEqualTo(revisions);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM expenses WHERE refund_amount = 0 AND refunded_on IS NULL",
                Integer.class))
        .isEqualTo(2);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM expense_revisions WHERE refund_amount = 0", Integer.class))
        .isEqualTo(1);
  }
}
