package com.bifos.accountbook.expense.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.shared.AbstractControllerTest;
import java.math.BigDecimal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;

@DisplayName("지출 목록 조회의 날짜 로그")
class ExpenseDateFilterLogTest extends AbstractControllerTest {

  private final Logger logger = (Logger) LoggerFactory.getLogger(ExpenseService.class);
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

  @ParameterizedTest(name = "{0}")
  @ValueSource(strings = {"startDate", "endDate"})
  @DisplayName("형식이 틀린 날짜는 무시하고 어느 칸이 틀렸는지만 WARN 으로 남긴다")
  void invalidDateLogsFieldNameOnly(String field) throws Exception {
    Family family = fixtures.getDefaultFamily();
    fixtures
        .expenses
        .expense(family, fixtures.categories.category(family).name("식비").build())
        .amount(new BigDecimal("1000"))
        .build();
    appender.list.clear();

    mockMvc
        .perform(
            get("/api/v1/families/{familyUuid}/expenses", family.getUuid().getValue())
                .param(field, "secret-date"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.totalElements").value(1));

    assertThat(appender.list).hasSize(1);
    ILoggingEvent event = appender.list.getFirst();
    assertThat(event.getLevel()).isEqualTo(Level.WARN);
    assertThat(event.getFormattedMessage()).contains(field).doesNotContain("secret-date");
    assertThat(event.getThrowableProxy()).isNull();
  }
}
