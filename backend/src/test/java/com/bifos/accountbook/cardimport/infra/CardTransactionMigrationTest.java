package com.bifos.accountbook.cardimport.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@DisplayName("카드 거래 마이그레이션")
class CardTransactionMigrationTest {

  @Test
  @DisplayName("기존 테이블 없이도 실행되고, 거래 번호는 가족 안에서만 유일하다")
  void createsTables() {
    DriverManagerDataSource dataSource =
        new DriverManagerDataSource(
            "jdbc:h2:mem:card-transaction-migration;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
    // 다른 테이블이 하나도 없는 DB 에서 통과하므로 기존 테이블을 고치지 않는다는 뜻이다
    Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .baselineOnMigrate(true)
        .baselineVersion("20261225.1500")
        .target("20261225.1600")
        .load()
        .baseline();
    Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .target("20261225.1600")
        .load()
        .migrate();
    JdbcTemplate jdbc = new JdbcTemplate(dataSource);

    insertCancellation(jdbc, "a", "family-1");
    insertCancellation(jdbc, "b", "family-2");
    assertThatThrownBy(() -> insertCancellation(jdbc, "c", "family-1"))
        .isInstanceOf(DuplicateKeyException.class);
    insertTransaction(jdbc, "a", "family-1");
    insertTransaction(jdbc, "b", "family-2");
    assertThatThrownBy(() -> insertTransaction(jdbc, "c", "family-1"))
        .isInstanceOf(DuplicateKeyException.class);
    assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM card_transactions", Integer.class))
        .isEqualTo(2);
  }

  private static void insertTransaction(JdbcTemplate jdbc, String uuid, String family) {
    jdbc.update(
        "INSERT INTO card_transactions (uuid, family_uuid, user_uuid, transaction_number,"
            + " card_company, transaction_date, amount, merchant, record_type, record_uuid,"
            + " created_record, other_reading, created_at) VALUES (?, ?, 'u', 'A:1', 'lotte',"
            + " '2026-12-24', 4500, '예시카페', 'EXPENSE', 'e', TRUE, FALSE, '2026-12-25 10:00:00')",
        uuid,
        family);
  }

  private static void insertCancellation(JdbcTemplate jdbc, String uuid, String family) {
    jdbc.update(
        "INSERT INTO card_cancellations (uuid, family_uuid, user_uuid, transaction_number,"
            + " card_company, cancellation_date, amount, merchant, closed_at, created_at)"
            + " VALUES (?, ?, 'u', 'C:1', 'lotte', '2026-12-24', 4500, '예시카페',"
            + " '2026-12-25 10:00:00', '2026-12-25 10:00:00')",
        uuid,
        family);
  }
}
