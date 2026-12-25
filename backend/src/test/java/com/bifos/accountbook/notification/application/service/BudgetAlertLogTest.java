package com.bifos.accountbook.notification.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.shared.TestFixturesSupport;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;

@DisplayName("예산 알림 검사 로그")
class BudgetAlertLogTest extends TestFixturesSupport {

  @Autowired private BudgetAlertService budgetAlertService;

  private final Logger logger = (Logger) LoggerFactory.getLogger(BudgetAlertService.class);
  private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

  @BeforeEach
  void setUp() {
    appender.start();
    logger.addAppender(appender);
  }

  @AfterEach
  void tearDown() {
    logger.detachAppender(appender);
    appender.stop();
  }

  @Test
  @DisplayName("월 지출 합계와 예산 금액은 빼고 가족, 달, 비율만 남긴다")
  void budgetCheckLogsFamilyMonthAndPercentageOnly() {
    LocalDateTime date = LocalDateTime.of(2026, 3, 15, 12, 0);
    Family family =
        fixtures
            .families
            .family()
            .owner(fixtures.getDefaultUser())
            .budget(new BigDecimal("7654321"))
            .build();
    fixtures
        .expenses
        .expense(family, fixtures.categories.category(family).name("식비").build())
        .amount(new BigDecimal("4567891"))
        .date(date)
        .build();
    appender.list.clear();

    budgetAlertService.checkAndCreateBudgetAlert(family.getUuid(), date);

    assertThat(appender.list)
        .extracting(ILoggingEvent::getFormattedMessage)
        .noneMatch(message -> message.contains("7654321") || message.contains("4567891"))
        .anySatisfy(
            message ->
                assertThat(message)
                    .contains(
                        "Budget check", String.valueOf(family.getUuid()), "2026-03", "59.68%"));
  }
}
