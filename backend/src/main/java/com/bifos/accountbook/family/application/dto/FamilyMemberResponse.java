package com.bifos.accountbook.family.application.dto;

import com.bifos.accountbook.family.domain.entity.FamilyMember;
import com.bifos.accountbook.family.domain.value.FamilyMemberRole;
import com.bifos.accountbook.user.domain.entity.User;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 가족의 활성 구성원 한 명. 목록은 가입 시각 오름차순이다. name 과 image 는 null 일 수 있다. */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FamilyMemberResponse {

  private String userUuid;
  private String name;
  private String email;
  private String image;
  private FamilyMemberRole role;
  private LocalDateTime joinedAt;

  public static FamilyMemberResponse from(FamilyMember member) {
    User user = member.getUser();
    return FamilyMemberResponse.builder()
        .userUuid(member.getUserUuid().getValue())
        .name(user.getName())
        .email(user.getEmail())
        .image(user.getImage())
        .role(member.getRole())
        .joinedAt(member.getJoinedAt())
        .build();
  }
}
