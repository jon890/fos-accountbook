package com.bifos.accountbook.installment.application.dto;

import com.bifos.accountbook.installment.domain.entity.Installment;
import com.bifos.accountbook.installment.domain.value.InstallmentSchedule;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 할부 한 건과 진행 상황. 계산한 칸은 한국 업무 날짜의 이번 달 기준이다 (ADR-B27). */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InstallmentResponse {

  private String uuid;

  /** 등록한 사람. */
  private String userUuid;

  private String name;
  private BigDecimal totalAmount;
  private int installmentMonths;
  private String startMonth;

  /** 마지막 결제 월(YYYY-MM). 첫 결제 월에서 개월 수 - 1 달 뒤다. */
  private String endMonth;

  private String memo;

  /** 2회차부터의 월 납부액. 총 금액을 개월 수로 나눠 원 단위로 내린다. */
  private BigDecimal monthlyAmount;

  /** 1회차 납부액. 나누고 남은 끝전을 더한 값이다. */
  private BigDecimal firstMonthAmount;

  /** 이번 달까지 낸 회차 수. 0 부터 개월 수까지다. */
  private int currentRound;

  /** 이번 달에 내는 금액. 결제 기간 밖이면 0 이다. */
  private BigDecimal thisMonthAmount;

  /** 이번 달 회차까지 낸 뒤 남은 금액. */
  private BigDecimal remainingAmount;

  /** UPCOMING(첫 결제 월 전), IN_PROGRESS, COMPLETED(마지막 결제 월 뒤). */
  private String progress;

  private LocalDateTime createdAt;
  private LocalDateTime updatedAt;

  public static InstallmentResponse from(Installment installment, InstallmentSchedule schedule) {
    return InstallmentResponse.builder()
        .uuid(installment.getUuid().getValue())
        .userUuid(installment.getUserUuid().getValue())
        .name(installment.getName())
        .totalAmount(installment.getTotalAmount().setScale(0, RoundingMode.DOWN))
        .installmentMonths(installment.getInstallmentMonths())
        .startMonth(installment.getStartMonth())
        .endMonth(schedule.endMonth().toString())
        .memo(installment.getMemo())
        .monthlyAmount(schedule.monthlyAmount())
        .firstMonthAmount(schedule.firstMonthAmount())
        .currentRound(schedule.currentRound())
        .thisMonthAmount(schedule.thisMonthAmount())
        .remainingAmount(schedule.remainingAmount())
        .progress(schedule.progress().name())
        .createdAt(installment.getCreatedAt())
        .updatedAt(installment.getUpdatedAt())
        .build();
  }
}
