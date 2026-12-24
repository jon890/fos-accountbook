package com.bifos.accountbook.recurring.presentation.dto;

import com.bifos.accountbook.category.application.dto.CategoryInfo;
import com.bifos.accountbook.recurring.application.dto.RecurringExpenseDto;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseMonthStatus;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecurringExpenseResponse {

  private String uuid;
  private String familyUuid;
  private String categoryUuid;
  private CategoryInfo category;
  private String userUuid;
  private String name;
  private BigDecimal amount;

  /** 납부일. 말일이면 31 이다 */
  private int dayOfMonth;

  private boolean lastDay;

  /** 납부하는 달 1~12. 오름차순이다 */
  private List<Integer> payMonths;

  private RecurringExpenseRecordMode recordMode;

  /** 조회한 달의 예정일. 내지 않는 달이면 null 이다 */
  private LocalDate dueDate;

  /** 조회한 달의 상태 */
  private RecurringExpenseMonthStatus monthStatus;

  private String status;
  private boolean generatedThisMonth;
  private LocalDateTime createdAt;
  private LocalDateTime updatedAt;

  public static RecurringExpenseResponse from(RecurringExpenseDto.Response dto) {
    return RecurringExpenseResponse.builder()
        .uuid(dto.getUuid())
        .familyUuid(dto.getFamilyUuid())
        .categoryUuid(dto.getCategoryUuid())
        .category(dto.getCategory())
        .userUuid(dto.getUserUuid())
        .name(dto.getName())
        .amount(dto.getAmount())
        .dayOfMonth(dto.getDayOfMonth())
        .lastDay(dto.isLastDay())
        .payMonths(dto.getPayMonths())
        .recordMode(dto.getRecordMode())
        .dueDate(dto.getDueDate())
        .monthStatus(dto.getMonthStatus())
        .status(dto.getStatus().name())
        .generatedThisMonth(dto.isGeneratedThisMonth())
        .createdAt(dto.getCreatedAt())
        .updatedAt(dto.getUpdatedAt())
        .build();
  }
}
