package com.bifos.accountbook.invitation.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bifos.accountbook.family.application.dto.CreateFamilyRequest;
import com.bifos.accountbook.family.application.service.FamilyService;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.entity.FamilyMember;
import com.bifos.accountbook.family.domain.repository.FamilyMemberRepository;
import com.bifos.accountbook.family.domain.value.FamilyMemberRole;
import com.bifos.accountbook.invitation.domain.entity.Invitation;
import com.bifos.accountbook.invitation.domain.repository.InvitationRepository;
import com.bifos.accountbook.shared.AbstractControllerTest;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

@DisplayName("초대장 컨트롤러 통합 테스트")
class InvitationControllerTest extends AbstractControllerTest {

  @Autowired private InvitationRepository invitationRepository;
  @Autowired private FamilyService familyService;
  @Autowired private FamilyMemberRepository familyMemberRepository;

  private User testUser;
  private Family testFamily;
  private Invitation testInvitation;

  @BeforeEach
  void setUp() {
    doTransactionWithoutResult(
        () -> {
          testUser = fixtures.getDefaultUser();
          testFamily = fixtures.families.family().owner(testUser).build();
          testInvitation =
              invitationRepository.save(
                  Invitation.builder()
                      .familyUuid(testFamily.getUuid())
                      .inviterUserUuid(testUser.getUuid())
                      .token("TEST-TOKEN-12345678901234567890123")
                      .expiresAt(LocalDateTime.now().plusDays(3))
                      .build());
        });
  }

  @Test
  @DisplayName("유효한 토큰으로 초대장 조회 시 inviter와 memberCount가 포함된다")
  void getInvitationByToken_ReturnsInviterAndMemberCount() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/invitations/token/{token}", testInvitation.getToken())
                .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.success").value(true))
        .andExpect(jsonPath("$.data.familyName").value(testFamily.getName()))
        .andExpect(jsonPath("$.data.inviter").exists())
        .andExpect(jsonPath("$.data.inviter.name").value(testUser.getName()))
        .andExpect(jsonPath("$.data.memberCount").isNumber());
  }

  @Test
  @DisplayName("초대장 응답에 이메일 등 민감 정보가 포함되지 않는다")
  void getInvitationByToken_DoesNotExposePrivateInfo() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/invitations/token/{token}", testInvitation.getToken())
                .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.inviter.email").doesNotExist())
        .andExpect(jsonPath("$.data.inviter.phone").doesNotExist())
        .andExpect(jsonPath("$.data.inviter.uuid").doesNotExist());
  }

  @Test
  @DisplayName("만료된 토큰으로 조회하면 400 에러가 발생한다")
  void getInvitationByToken_ExpiredToken_Returns400() throws Exception {
    Invitation expiredInvitation =
        doTransaction(
            () ->
                invitationRepository.save(
                    Invitation.builder()
                        .familyUuid(testFamily.getUuid())
                        .inviterUserUuid(testUser.getUuid())
                        .token("EXPIRED-TOKEN-12345678901234567")
                        .expiresAt(LocalDateTime.now().minusDays(1))
                        .build()));

    mockMvc
        .perform(
            get("/api/v1/invitations/token/{token}", expiredInvitation.getToken())
                .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("존재하지 않는 토큰으로 조회하면 400 에러가 발생한다")
  void getInvitationByToken_InvalidToken_Returns400() throws Exception {
    mockMvc
        .perform(
            get("/api/v1/invitations/token/{token}", "NONEXISTENT-TOKEN-123456789012")
                .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest());
  }

  @Test
  @DisplayName("삭제된 가족의 초대를 수락하면 404 이고 구성원으로 추가되지 않는다")
  void acceptInvitation_DeletedFamily_Returns404() throws Exception {
    // Given: 초대 링크를 만든 뒤 소유자가 가족을 삭제한다
    CustomUuid familyUuid =
        CustomUuid.from(
            familyService
                .createFamily(
                    testUser.getUuid(), CreateFamilyRequest.builder().name("삭제할 가족").build())
                .getUuid());
    invitationRepository.save(
        Invitation.builder()
            .familyUuid(familyUuid)
            .inviterUserUuid(testUser.getUuid())
            .token("DELETED-FAMILY-TOKEN-1234567890")
            .expiresAt(LocalDateTime.now().plusDays(3))
            .build());
    familyService.deleteFamily(testUser.getUuid(), familyUuid);
    User invitee = fixtures.users.getOtherUser();
    fixtures.users.setSecurityContext(invitee);

    // When & Then
    mockMvc
        .perform(
            post("/api/v1/invitations/accept")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"DELETED-FAMILY-TOKEN-1234567890\"}"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("F001"));
    assertThat(
            familyMemberRepository.existsActiveByFamilyUuidAndUserUuid(
                familyUuid, invitee.getUuid()))
        .isFalse();
  }

  @Test
  @DisplayName("가족을 만든 사람은 초대 링크를 만들고 목록에서 토큰을 본다")
  void owner_CreatesAndListsInvitations() throws Exception {
    CustomUuid familyUuid = createFamilyOwnedByTestUser();

    mockMvc
        .perform(post("/api/v1/invitations/families/{familyUuid}", familyUuid.getValue()))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.token").isNotEmpty());

    mockMvc
        .perform(get("/api/v1/invitations/families/{familyUuid}", familyUuid.getValue()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.length()").value(1))
        .andExpect(jsonPath("$.data[0].token").isNotEmpty());
  }

  @Test
  @DisplayName("가족을 만들지 않은 구성원이 초대 링크를 만들면 403(A005)이고 초대가 생기지 않는다")
  void createInvitation_Member_Returns403() throws Exception {
    CustomUuid familyUuid = createFamilyOwnedByTestUser();
    fixtures.users.setSecurityContext(joinAsMember(familyUuid));

    mockMvc
        .perform(post("/api/v1/invitations/families/{familyUuid}", familyUuid.getValue()))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("A005"));

    assertThat(invitationRepository.findActiveByFamilyUuid(familyUuid, LocalDateTime.now()))
        .isEmpty();
  }

  @Test
  @DisplayName("구성원이 아닌 사람이 초대 링크를 만들면 403(F003)이고 초대가 생기지 않는다")
  void createInvitation_NonMember_Returns403() throws Exception {
    CustomUuid familyUuid = createFamilyOwnedByTestUser();
    fixtures.users.setSecurityContext(fixtures.users.getOtherUser());

    mockMvc
        .perform(post("/api/v1/invitations/families/{familyUuid}", familyUuid.getValue()))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("F003"));

    assertThat(invitationRepository.findActiveByFamilyUuid(familyUuid, LocalDateTime.now()))
        .isEmpty();
  }

  @Test
  @DisplayName("목록에는 토큰이 있어 구성원과 구성원이 아닌 사람은 초대 목록을 조회하지 못한다")
  void getFamilyInvitations_NotOwner_Returns403() throws Exception {
    CustomUuid familyUuid = createFamilyOwnedByTestUser();
    saveInvitation(familyUuid, testUser, "LIST-TOKEN-123456789012345678901");

    fixtures.users.setSecurityContext(joinAsMember(familyUuid));
    mockMvc
        .perform(get("/api/v1/invitations/families/{familyUuid}", familyUuid.getValue()))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("A005"))
        .andExpect(jsonPath("$.data").doesNotExist());

    fixtures.users.setSecurityContext(fixtures.users.getOtherUser());
    mockMvc
        .perform(get("/api/v1/invitations/families/{familyUuid}", familyUuid.getValue()))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("F003"));
  }

  @Test
  @DisplayName("구성원이 전에 만든 초대 링크도 그대로 열리고 수락된다")
  void memberCreatedInvitation_StillWorks() throws Exception {
    CustomUuid familyUuid = createFamilyOwnedByTestUser();
    String token = "MEMBER-MADE-TOKEN-12345678901234";
    saveInvitation(familyUuid, joinAsMember(familyUuid), token);
    User invitee = fixtures.users.getOtherUser();
    fixtures.users.setSecurityContext(invitee);

    mockMvc
        .perform(get("/api/v1/invitations/token/{token}", token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.familyUuid").value(familyUuid.getValue()));
    mockMvc
        .perform(
            post("/api/v1/invitations/accept")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\"}"))
        .andExpect(status().isOk());

    assertThat(
            familyMemberRepository.existsActiveByFamilyUuidAndUserUuid(
                familyUuid, invitee.getUuid()))
        .isTrue();
  }

  /** 가족 fixture 는 만든 사람도 MEMBER 로 저장하므로, 역할이 필요한 테스트는 실제 가족 생성을 쓴다. */
  private CustomUuid createFamilyOwnedByTestUser() {
    return CustomUuid.from(
        familyService
            .createFamily(testUser.getUuid(), CreateFamilyRequest.builder().name("초대할 가족").build())
            .getUuid());
  }

  private User joinAsMember(CustomUuid familyUuid) {
    User member = fixtures.users.getOtherUser();
    familyMemberRepository.save(
        FamilyMember.builder()
            .familyUuid(familyUuid)
            .userUuid(member.getUuid())
            .role(FamilyMemberRole.MEMBER)
            .build());
    return member;
  }

  private void saveInvitation(CustomUuid familyUuid, User inviter, String token) {
    invitationRepository.save(
        Invitation.builder()
            .familyUuid(familyUuid)
            .inviterUserUuid(inviter.getUuid())
            .token(token)
            .expiresAt(LocalDateTime.now().plusDays(3))
            .build());
  }
}
