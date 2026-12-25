package com.bifos.accountbook.shared.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;
import com.bifos.accountbook.shared.AbstractControllerTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;

@DisplayName("거절한 값과 예외 로그")
class RejectedValueLogTest extends AbstractControllerTest {

  private final Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
  private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
  private String incomesPath;

  @BeforeEach
  void setUp() {
    fixtures.getDefaultUser();
    incomesPath =
        "/api/v1/families/" + fixtures.getDefaultFamily().getUuid().getValue() + "/incomes";
    appender.start();
    logger.addAppender(appender);
  }

  @AfterEach
  void tearDown() {
    logger.detachAppender(appender);
    appender.stop();
  }

  @Test
  @DisplayName("본문 검증에 실패하면 필드와 어긴 규칙만 WARN 으로 남긴다")
  void validationFailureLogsFieldAndConstraintOnly() throws Exception {
    mockMvc
        .perform(
            post(incomesPath)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"categoryUuid\":\"any\",\"amount\":-7654321}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[0].field").value("amount"))
        .andExpect(jsonPath("$.errors[0].rejectedValue").value(-7654321))
        .andExpect(jsonPath("$.errors[0].message").value("금액은 0보다 커야 합니다"));

    assertThat(loggedText()).doesNotContain("7654321").contains("amount", "DecimalMin");
    assertWarnWithoutStack();
  }

  @Test
  @DisplayName("파라미터 형식이 틀리면 이름과 필요한 타입만 WARN 으로 남긴다")
  void typeMismatchLogsParameterAndRequiredTypeOnly() throws Exception {
    mockMvc
        .perform(get(incomesPath).param("page", "secret-page"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.field").value("page"))
        .andExpect(jsonPath("$.error.rejectedValue").value("secret-page"));

    assertThat(loggedText()).doesNotContain("secret-page").contains("page", "Integer");
    assertWarnWithoutStack();
  }

  @Test
  @DisplayName("잘못된 인자 예외는 메시지를 빼고 예외 종류와 스택을 남긴다")
  void illegalArgumentLogsStackWithoutMessage() throws Exception {
    mockMvc
        .perform(get(incomesPath).param("startDate", "secret-date"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("날짜 형식이 올바르지 않습니다: secret-date"));

    assertThat(loggedText())
        .doesNotContain("secret-date")
        .contains("java.lang.IllegalArgumentException", "IncomeSearchRequest.parseDateTime");
    assertThat(singleEvent().getLevel()).isEqualTo(Level.ERROR);
  }

  @Test
  @DisplayName("잘못된 인자 예외의 원인도 메시지를 빼고 종류와 스택을 남긴다")
  void illegalArgumentCauseLogsStackWithoutMessage() throws Exception {
    mockMvc
        .perform(get(incomesPath).param("categoryUuid", "secret-uuid"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Invalid UUID format: secret-uuid"));

    assertThat(loggedText())
        .doesNotContain("secret-uuid")
        .contains("Caused by: ", "java.util.UUID.fromString", "CustomUuid.<init>");
    assertThat(singleEvent().getLevel()).isEqualTo(Level.ERROR);
  }

  @Test
  @DisplayName("없는 경로에 담긴 초대 토큰을 남기지 않는다")
  void missingResourceDoesNotLogInvitationToken() throws Exception {
    String path = "/api/v1/invitations/token/secret-invitation/extra";

    mockMvc
        .perform(get(path))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.message").value("요청한 리소스를 찾을 수 없습니다: " + path))
        .andExpect(jsonPath("$.error.rejectedValue").value(path));

    assertThat(loggedText()).doesNotContain("secret-invitation").contains("GET");
    assertWarnWithoutStack();
  }

  private void assertWarnWithoutStack() {
    assertThat(singleEvent().getLevel()).isEqualTo(Level.WARN);
    assertThat(singleEvent().getThrowableProxy()).isNull();
  }

  /** 로그 문구에 예외의 메시지, 스택, 원인 예외까지 붙인 글. 운영 로그에 찍히는 모습과 같다. */
  private String loggedText() {
    ILoggingEvent event = singleEvent();
    return event.getFormattedMessage()
        + "\n"
        + ThrowableProxyUtil.asString(event.getThrowableProxy());
  }

  private ILoggingEvent singleEvent() {
    assertThat(appender.list).hasSize(1);
    return appender.list.getFirst();
  }
}
