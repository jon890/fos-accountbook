package com.bifos.accountbook.paymentmethod.infra;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** 결제수단 테이블과 칸을 더하는 마이그레이션이 이미 있는 지출을 바꾸지 않는지 본다. */
@DisplayName("결제수단 마이그레이션")
class PaymentMethodMigrationTest {

  private static final String EXISTING_EXPENSES =
      "SELECT uuid, amount, refund_amount, description, date, created_at, updated_at"
          + " FROM expenses ORDER BY id";

  @Test
  @DisplayName("기존 지출은 메모, 금액, 날짜, 수정 시각이 그대로이고 결제수단이 없는 것으로 읽힌다")
  void keepsExistingRows() {
    DriverManagerDataSource dataSource =
        new DriverManagerDataSource(
            "jdbc:h2:mem:payment-method-migration;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
    JdbcTemplate jdbc = new JdbcTemplate(dataSource);
    // H2 가 앞선 마이그레이션의 MySQL 문법을 모두 읽지 못해 필요한 칸만 직접 만든다
    jdbc.execute(
        "CREATE TABLE expenses (id BIGINT AUTO_INCREMENT PRIMARY KEY, uuid VARCHAR(36) NOT NULL,"
            + " family_uuid VARCHAR(36) NOT NULL, amount DECIMAL(12, 2) NOT NULL,"
            + " refund_amount DECIMAL(12, 2) NOT NULL, description TEXT, date DATETIME(3) NOT NULL,"
            + " created_at DATETIME(3) NOT NULL, updated_at DATETIME(3) NOT NULL"
            + " DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3))");
    jdbc.update(
        "INSERT INTO expenses (uuid, family_uuid, amount, refund_amount, description, date,"
            + " created_at, updated_at) VALUES"
            + " ('a', 'f', 69200.00, 49200.00, '병원 | 생활비 카드', '2026-11-10 14:30:00',"
            + " '2026-11-10 14:31:00.123', '2026-11-11 09:00:00.456'),"
            + " ('b', 'f', 1234.50, 0, NULL, '2026-12-03 00:00:00',"
            + " '2026-12-03 08:00:00', '2026-12-03 08:00:00')");
    final List<Map<String, Object>> expenses = jdbc.queryForList(EXISTING_EXPENSES);

    Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .baselineOnMigrate(true)
        .baselineVersion("20261225.1300")
        .target("20261225.1400")
        .load()
        .migrate();

    assertThat(jdbc.queryForList(EXISTING_EXPENSES)).isEqualTo(expenses);
    assertThat(
            jdbc.queryForObject(
                "SELECT COUNT(*) FROM expenses WHERE payment_method_uuid IS NULL", Integer.class))
        .isEqualTo(2);
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM payment_methods", Integer.class)).isZero();
  }
}
