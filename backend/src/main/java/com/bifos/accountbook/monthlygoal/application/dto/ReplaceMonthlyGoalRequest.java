package com.bifos.accountbook.monthlygoal.application.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 한 달 목표를 통째로 바꾸는 요청 (ADR-B30). 빈 items 는 그 달 목표를 모두 없앤다. */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class ReplaceMonthlyGoalRequest {

  /** 요청한 쪽이 읽었던 그 달 버전. 저장한 적이 없는 달은 0 이다. */
  @NotNull(message = "expectedVersion 은 필수입니다")
  @Min(value = 0, message = "expectedVersion 은 0 이상이어야 합니다")
  private Integer expectedVersion;

  @NotNull(message = "items 는 필수입니다")
  @Valid
  private List<@NotNull(message = "items 의 원소는 null 일 수 없습니다") Item> items;

  /** 카테고리 한 줄. */
  @Getter
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Item {

    @NotBlank(message = "categoryUuid 는 필수입니다")
    private String categoryUuid;

    @NotNull(message = "목표 금액은 필수입니다")
    @DecimalMin(value = "0", message = "목표 금액은 0 이상이어야 합니다")
    @Digits(integer = 13, fraction = 0, message = "목표 금액은 원 단위 정수여야 합니다")
    private BigDecimal amount;

    @NotNull(message = "근거는 필수입니다")
    @Size(min = 1, max = 200, message = "근거는 1~200자여야 합니다")
    @Pattern(regexp = "[^\\r\\n]*", message = "근거는 한 줄이어야 합니다")
    private String reason;
  }
}
