package com.bifos.accountbook.installment.application.dto;

import com.bifos.accountbook.installment.domain.entity.Installment;
import com.bifos.accountbook.installment.domain.value.InstallmentStatus;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;

/** 다른 모듈이 거래와 대조할 할부. 지운 할부도 담는다. */
public record InstallmentRecord(
    CustomUuid uuid,
    YearMonth startMonth,
    int installmentMonths,
    BigDecimal totalAmount,
    String name,
    boolean deleted,
    LocalDateTime createdAt) {

  public static InstallmentRecord from(Installment installment) {
    return new InstallmentRecord(
        installment.getUuid(),
        YearMonth.parse(installment.getStartMonth()),
        installment.getInstallmentMonths(),
        installment.getTotalAmount(),
        installment.getName(),
        installment.getStatus() == InstallmentStatus.DELETED,
        installment.getCreatedAt());
  }
}
