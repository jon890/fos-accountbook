package com.bifos.accountbook.recurring.application.dto;

import com.bifos.accountbook.category.application.dto.CategoryInfo;
import com.bifos.accountbook.recurring.domain.entity.RecurringExpense;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseMonthStatus;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseRecordMode;
import com.bifos.accountbook.recurring.domain.value.RecurringExpenseStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

public class RecurringExpenseDto {

  /** 납부일은 dayOfMonth 나 lastDay 가운데 하나로 정한다. payMonths 와 recordMode 의 null 은 매달과 자동 기록이다. */
  @Getter
  @Builder
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Create {
    private String categoryUuid;
    private String name;
    private BigDecimal amount;
    private Integer dayOfMonth;
    private Boolean lastDay;
    private List<Integer> payMonths;
    private RecurringExpenseRecordMode recordMode;
  }

  /** null 인 값은 바꾸지 않는다. */
  @Getter
  @Builder
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Update {
    private String categoryUuid;
    private String name;
    private BigDecimal amount;
    private Integer dayOfMonth;
    private Boolean lastDay;
    private List<Integer> payMonths;
    private RecurringExpenseRecordMode recordMode;
  }

  /** 확인해서 기록할 값. date 가 null 이면 예정일로 기록한다. */
  public record Confirm(YearMonth month, BigDecimal amount, LocalDate date) {}

  /** 조회한 달의 합계와 설정 목록, 오늘 기준의 확인 대기. */
  public record Overview(
      BigDecimal totalMonthlyAmount,
      List<Response> items,
      List<PendingConfirmation> pendingConfirmations) {}

  /** 확인을 기다리는 예정 건. 금액은 설정 금액이다. */
  public record PendingConfirmation(
      String recurringExpenseUuid,
      String name,
      BigDecimal amount,
      String categoryUuid,
      CategoryInfo category,
      YearMonth month,
      LocalDate dueDate) {

    public static PendingConfirmation of(
        RecurringExpense entity, CategoryInfo category, YearMonth month) {
      return new PendingConfirmation(
          entity.getUuid().getValue(),
          entity.getName(),
          entity.getAmount(),
          entity.getCategoryUuid(),
          category,
          month,
          entity.schedule().dueDateIn(month));
    }
  }

  @Getter
  @Builder
  @NoArgsConstructor
  @AllArgsConstructor
  public static class Response {
    private String uuid;
    private String familyUuid;
    private String categoryUuid;
    private CategoryInfo category;
    private String userUuid;
    private String name;
    private BigDecimal amount;

    /** 말일이면 31 이다. */
    private int dayOfMonth;

    private boolean lastDay;
    private List<Integer> payMonths;
    private RecurringExpenseRecordMode recordMode;

    /** 조회한 달의 예정일. 내지 않는 달이면 null 이다. */
    private LocalDate dueDate;

    private RecurringExpenseMonthStatus monthStatus;
    private RecurringExpenseStatus status;
    private boolean generatedThisMonth;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public static Response from(
        RecurringExpense entity,
        YearMonth month,
        boolean recorded,
        RecurringExpenseMonthStatus monthStatus,
        CategoryInfo category) {
      var schedule = entity.schedule();
      return Response.builder()
          .uuid(entity.getUuid().getValue())
          .familyUuid(entity.getFamilyUuid())
          .categoryUuid(entity.getCategoryUuid())
          .category(category)
          .userUuid(entity.getUserUuid())
          .name(entity.getName())
          .amount(entity.getAmount())
          .dayOfMonth(schedule.displayDay())
          .lastDay(schedule.lastDay())
          .payMonths(schedule.payMonths())
          .recordMode(schedule.recordMode())
          .dueDate(schedule.dueDateIn(month))
          .monthStatus(monthStatus)
          .status(entity.getStatus())
          .generatedThisMonth(recorded)
          .createdAt(entity.getCreatedAt())
          .updatedAt(entity.getUpdatedAt())
          .build();
    }
  }
}
