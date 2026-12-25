package com.bifos.accountbook.invitation.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.invitation.domain.entity.Invitation;
import com.bifos.accountbook.invitation.domain.repository.InvitationRepository;
import com.bifos.accountbook.shared.AbstractControllerTest;
import com.bifos.accountbook.user.domain.entity.User;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

@DisplayName("초대 토큰 로그")
class InvitationTokenLogTest extends AbstractControllerTest {

  private static final String TOKEN = "secret-invitation-token-123456789";
  private static final String TOKEN_PREFIX = TOKEN.substring(0, 8);

  @Autowired private InvitationRepository invitationRepository;

  private final Logger logger = (Logger) LoggerFactory.getLogger(InvitationController.class);
  private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

  @BeforeEach
  void setUp() {
    User owner = fixtures.getDefaultUser();
    Family family = fixtures.families.family().owner(owner).build();
    invitationRepository.save(
        Invitation.builder()
            .familyUuid(family.getUuid())
            .inviterUserUuid(owner.getUuid())
            .token(TOKEN)
            .expiresAt(LocalDateTime.now().plusDays(3))
            .build());
    appender.start();
    logger.addAppender(appender);
  }

  @AfterEach
  void tearDown() {
    logger.detachAppender(appender);
    appender.stop();
  }

  @Test
  @DisplayName("초대를 조회하면 토큰의 일부도 남기지 않는다")
  void getInvitationByTokenDoesNotLogToken() throws Exception {
    mockMvc.perform(get("/api/v1/invitations/token/{token}", TOKEN)).andExpect(status().isOk());

    assertThat(singleMessage()).doesNotContain(TOKEN_PREFIX);
  }

  @Test
  @DisplayName("초대를 수락하면 사용자만 남기고 토큰의 일부도 남기지 않는다")
  void acceptInvitationLogsUserWithoutToken() throws Exception {
    User invitee = fixtures.users.getOtherUser();
    fixtures.users.setSecurityContext(invitee);

    mockMvc
        .perform(
            post("/api/v1/invitations/accept")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + TOKEN + "\"}"))
        .andExpect(status().isOk());

    assertThat(singleMessage())
        .doesNotContain(TOKEN_PREFIX)
        .contains(String.valueOf(invitee.getUuid()));
  }

  private String singleMessage() {
    assertThat(appender.list).hasSize(1);
    return appender.list.getFirst().getFormattedMessage();
  }
}
