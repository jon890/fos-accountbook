package com.bifos.accountbook.recurring.presentation.dto;

import com.bifos.accountbook.recurring.application.dto.RecurringExpenseDto;
import java.math.BigDecimal;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GetRecurringExpensesResponse {

  /** 조회한 달에 내는 설정의 합계 */
  private BigDecimal totalMonthlyAmount;

  private List<RecurringExpenseResponse> items;

  /** 조회한 달과 관계없이 오늘 확인을 기다리는 예정 건. 예정일 순서다 */
  private List<PendingConfirmationResponse> pendingConfirmations;

  public static GetRecurringExpensesResponse from(RecurringExpenseDto.Overview overview) {
    return GetRecurringExpensesResponse.builder()
        .totalMonthlyAmount(overview.totalMonthlyAmount())
        .items(overview.items().stream().map(RecurringExpenseResponse::from).toList())
        .pendingConfirmations(
            overview.pendingConfirmations().stream()
                .map(PendingConfirmationResponse::from)
                .toList())
        .build();
  }
}
