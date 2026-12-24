package com.bifos.accountbook.recurring.presentation.dto;

import com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.validator.constraints.CodePointLength;

@Getter
@NoArgsConstructor
@AllArgsConstructor
public class CreateRecurringExpenseRequest {

  @NotBlank(message = "카테고리는 필수입니다")
  private String categoryUuid;

  @NotBlank(message = "이름은 필수입니다")
  // MySQL 의 VARCHAR(100) 처럼 이모지도 한 글자로 센다
  @CodePointLength(max = 100, message = "이름은 100자 이하여야 합니다")
  private String name;

  @NotNull(message = "금액은 필수입니다")
  @DecimalMin(value = "0.0", inclusive = false, message = "금액은 0보다 커야 합니다")
  @Digits(integer = 10, fraction = 2, message = "금액은 최대 10자리 정수와 2자리 소수를 가질 수 있습니다")
  private BigDecimal amount;

  /** 말일이 아니면 필수다. */
  @Min(value = 1, message = "결제일은 1 이상이어야 합니다")
  @Max(value = 31, message = "결제일은 31 이하여야 합니다")
  private Integer dayOfMonth;

  /** 말일이면 true 이고 dayOfMonth 를 보내지 않는다. 생략하면 false 다. */
  private Boolean lastDay;

  /** 납부하는 달 1~12. 생략하면 매달이다. */
  private List<Integer> payMonths;

  /** 기록 방식. 생략하면 자동 기록이다. */
  private RecurringExpenseRecordMode recordMode;
}
