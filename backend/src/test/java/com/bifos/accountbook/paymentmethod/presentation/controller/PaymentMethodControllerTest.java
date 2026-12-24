package com.bifos.accountbook.paymentmethod.presentation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.entity.FamilyMember;
import com.bifos.accountbook.family.domain.repository.FamilyMemberRepository;
import com.bifos.accountbook.family.domain.value.FamilyMemberRole;
import com.bifos.accountbook.family.domain.value.FamilyMemberStatus;
import com.bifos.accountbook.paymentmethod.application.dto.PaymentMethodRequest;
import com.bifos.accountbook.shared.AbstractControllerTest;
import com.bifos.accountbook.shared.MutableClock;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.domain.entity.User;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

@Import(MutableClock.Config.class)
@DisplayName("결제수단 API")
class PaymentMethodControllerTest extends AbstractControllerTest {

  @Autowired private MutableClock clock;
  @Autowired private FamilyMemberRepository familyMemberRepository;
  @Autowired private JdbcTemplate jdbcTemplate;

  private User user;
  private Family family;

  @BeforeEach
  void setUp() {
    user = fixtures.getDefaultUser();
    family = fixtures.getDefaultFamily();
  }

  @Test
  @DisplayName("한 사람이 추가한 결제수단을 다른 구성원이 목록에서 보고 이름을 바꾸고 삭제한다")
  void membersShareAndManagePaymentMethods() throws Exception {
    String uuid = added("생활비 카드");
    fixtures.users.setSecurityContext(joinedMember());

    mockMvc
        .perform(get(basePath()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.length()").value(1))
        .andExpect(jsonPath("$.data[0].uuid").value(uuid))
        .andExpect(jsonPath("$.data[0].name").value("생활비 카드"));
    rename(uuid, "공용 카드")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.uuid").value(uuid))
        .andExpect(jsonPath("$.data.name").value("공용 카드"));
    remove(uuid).andExpect(status().isOk());

    fixtures.users.setSecurityContext(user);
    assertNames();
  }

  @Test
  @DisplayName("다른 가족의 결제수단은 조회, 추가, 변경, 삭제가 모두 403 이고 내 가족 경로로 불러도 404 다")
  void otherFamilyIsRejected() throws Exception {
    final String uuid = added("생활비 카드");
    User outsider = fixtures.users.user().email("outsider@example.com").build();
    final Family outsiderFamily = fixtures.families.family().owner(outsider).build();
    fixtures.users.setSecurityContext(outsider);

    mockMvc.perform(get(basePath())).andExpect(status().isForbidden());
    add("남의 카드").andExpect(status().isForbidden());
    rename(uuid, "남의 카드").andExpect(status().isForbidden());
    remove(uuid).andExpect(status().isForbidden());

    String ownPath = "/api/v1/families/" + outsiderFamily.getUuid().getValue() + "/payment-methods";
    mockMvc.perform(get(ownPath)).andExpect(jsonPath("$.data.length()").value(0));
    mockMvc
        .perform(
            put(ownPath + "/" + uuid)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("남의 카드")))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("PM001"));
    mockMvc
        .perform(delete(ownPath + "/" + uuid))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("PM001"));

    fixtures.users.setSecurityContext(user);
    assertNames("생활비 카드");
  }

  @Test
  @DisplayName("처음 추가하면 201 과 created true 이고 이름의 앞뒤 공백을 떼고 연속 공백을 하나로 줄여 저장한다")
  void addNormalizesName() throws Exception {
    add("  생활비 \t　 카드 ")
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.data.uuid").isNotEmpty())
        .andExpect(jsonPath("$.data.name").value("생활비 카드"))
        .andExpect(jsonPath("$.data.created").value(true));
    assertNames("생활비 카드");
  }

  @Test
  @DisplayName("대소문자나 공백만 다른 이름을 다시 추가하면 새로 만들지 않고 저장된 표기의 기존 것을 200 으로 준다")
  void addReturnsExistingForSameName() throws Exception {
    String uuid = added("KB Card");

    add(" kb   CARD ")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.uuid").value(uuid))
        .andExpect(jsonPath("$.data.name").value("KB Card"))
        .andExpect(jsonPath("$.data.created").value(false));
    assertNames("KB Card");
  }

  @Test
  @DisplayName("다른 가족이 쓰는 이름은 따로 만든다")
  void sameNameInOtherFamilyIsSeparate() throws Exception {
    final String mine = added("생활비 카드");
    User outsider = fixtures.users.user().email("outsider@example.com").build();
    family = fixtures.families.family().owner(outsider).build();
    fixtures.users.setSecurityContext(outsider);

    assertThat(added("생활비 카드")).isNotEqualTo(mine);
  }

  @Test
  @DisplayName("삭제한 이름을 다시 추가하면 같은 UUID 로 되살아나고 이름은 새로 받은 표기다")
  void addRestoresDeleted() throws Exception {
    String uuid = added("kb card");
    remove(uuid).andExpect(status().isOk());
    assertNames();

    add("KB Card")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.data.uuid").value(uuid))
        .andExpect(jsonPath("$.data.name").value("KB Card"))
        .andExpect(jsonPath("$.data.created").value(false));
    assertNames("KB Card");
  }

  @Test
  @DisplayName("같은 이름으로 삭제한 것이 여럿이면 마지막에 삭제한 것을 되살린다")
  void addRestoresMostRecentlyDeleted() throws Exception {
    // 먼저 만든 것을 나중에 삭제해 만든 순서와 삭제한 순서를 다르게 한다
    final String first = added("잠깐");
    String second = added("생활비 카드");
    remove(second).andExpect(status().isOk());
    clock.advance(Duration.ofMinutes(1));
    rename(first, "생활비 카드").andExpect(status().isOk());
    remove(first).andExpect(status().isOk());

    add("생활비 카드").andExpect(status().isOk()).andExpect(jsonPath("$.data.uuid").value(first));
    assertNames("생활비 카드");
  }

  @Test
  @DisplayName("공백을 정리한 이름이 비었거나 50자를 넘으면 추가와 변경이 400 이고 50자는 받는다")
  void rejectsInvalidName() throws Exception {
    String uuid = added("생활비 카드");
    for (String name : new String[] {"", "   ", "　", "가".repeat(51)}) {
      add(name).andExpect(status().isBadRequest());
      rename(uuid, name).andExpect(status().isBadRequest());
    }
    add(null).andExpect(status().isBadRequest());
    assertNames("생활비 카드");

    add(" " + "가".repeat(50) + " ").andExpect(status().isCreated());
  }

  @Test
  @DisplayName("목록은 활성 결제수단만 이름순이다")
  void listIsOrderedByName() throws Exception {
    added("다 카드");
    added("가 카드");
    remove(added("라 카드"));
    added("나 카드");

    assertNames("가 카드", "나 카드", "다 카드");
  }

  @Test
  @DisplayName("다른 활성 결제수단과 대소문자나 공백만 다른 이름으로 바꾸면 409 PM002 이고 이름이 그대로다")
  void renameRejectsDuplicatedName() throws Exception {
    added("KB Card");
    String other = added("현금");

    rename(other, "kb  card")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PM002"));
    assertNames("KB Card", "현금");
  }

  @Test
  @DisplayName("자기 이름의 표기만 바꾸거나 삭제한 결제수단의 이름으로 바꾸는 것은 409 가 아니다")
  void renameAllowsOwnAndDeletedName() throws Exception {
    String uuid = added("kb card");
    rename(uuid, "KB  Card").andExpect(status().isOk());
    assertNames("KB Card");

    remove(added("현금"));
    rename(uuid, "현금").andExpect(status().isOk());
    assertNames("현금");
  }

  @Test
  @DisplayName("없거나 삭제한 결제수단의 이름 변경과 삭제는 404 PM001 이다")
  void missingOrDeletedIsNotFound() throws Exception {
    String deleted = added("생활비 카드");
    remove(deleted).andExpect(status().isOk());

    for (String uuid : List.of(deleted, CustomUuid.generate().getValue())) {
      rename(uuid, "새 이름")
          .andExpect(status().isNotFound())
          .andExpect(jsonPath("$.code").value("PM001"));
      remove(uuid).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("PM001"));
    }
    assertThat(
            jdbcTemplate.queryForObject(
                "SELECT status FROM payment_methods WHERE uuid = ?", String.class, deleted))
        .isEqualTo("DELETED");
  }

  private User joinedMember() {
    User member = fixtures.users.user().email("member@example.com").build();
    familyMemberRepository.save(
        FamilyMember.builder()
            .uuid(CustomUuid.generate())
            .familyUuid(family.getUuid())
            .userUuid(member.getUuid())
            .role(FamilyMemberRole.MEMBER)
            .status(FamilyMemberStatus.ACTIVE)
            .build());
    return member;
  }

  private void assertNames(String... names) throws Exception {
    String body =
        mockMvc
            .perform(get(basePath()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(objectMapper.readTree(body).get("data").findValuesAsText("name"))
        .containsExactly(names);
  }

  private String basePath() {
    return "/api/v1/families/" + family.getUuid().getValue() + "/payment-methods";
  }

  private String body(String name) throws Exception {
    return objectMapper.writeValueAsString(new PaymentMethodRequest(name));
  }

  private String added(String name) throws Exception {
    String response =
        add(name)
            .andExpect(status().is2xxSuccessful())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return objectMapper.readTree(response).at("/data/uuid").asText();
  }

  private ResultActions add(String name) throws Exception {
    return mockMvc.perform(
        post(basePath()).contentType(MediaType.APPLICATION_JSON).content(body(name)));
  }

  private ResultActions rename(String uuid, String name) throws Exception {
    return mockMvc.perform(
        put(basePath() + "/" + uuid).contentType(MediaType.APPLICATION_JSON).content(body(name)));
  }

  private ResultActions remove(String uuid) throws Exception {
    return mockMvc.perform(delete(basePath() + "/" + uuid));
  }
}
