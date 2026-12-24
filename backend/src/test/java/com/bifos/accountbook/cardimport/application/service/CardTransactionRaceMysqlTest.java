package com.bifos.accountbook.cardimport.application.service;

import com.bifos.accountbook.shared.value.CustomUuid;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 같은 시나리오를 실제 MySQL 의 기본 격리 수준(REPEATABLE READ)에서 본다.
 *
 * <p>backend/scripts/check-migrations-mysql.sh 가 실행한다.
 */
@Tag("mysql")
@EnabledIfSystemProperty(named = "accountbook.mysql.url", matches = ".+")
@SpringBootTest
@DisplayName("카드 거래의 동시 등록 MySQL 경합")
class CardTransactionRaceMysqlTest extends CardTransactionRaceScenarios {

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
    for (CustomUuid family : families) {
      for (String table :
          new String[] {
            "notifications",
            "expense_revisions",
            "expenses",
            "payment_methods",
            "card_transactions",
            "card_cancellations"
          }) {
        jdbcTemplate.update("DELETE FROM " + table + " WHERE family_uuid = ?", family.getValue());
      }
    }
  }
}
