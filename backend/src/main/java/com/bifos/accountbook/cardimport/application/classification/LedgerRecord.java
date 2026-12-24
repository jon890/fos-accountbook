package com.bifos.accountbook.cardimport.application.classification;

import com.bifos.accountbook.cardimport.domain.value.CardRecordType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;

/**
 * 대조할 지출이나 할부.
 *
 * @param date 할부는 null
 * @param startMonth 할부의 첫 결제 월. 지출은 null
 * @param installmentMonths 지출은 null
 * @param amount 결제 금액이나 할부 총액
 * @param description 지출의 메모나 할부의 이름
 * @param createdAt 이 요청이 새로 만들 기록은 null
 */
public record LedgerRecord(
    RecordKey key,
    LocalDate date,
    YearMonth startMonth,
    Integer installmentMonths,
    BigDecimal amount,
    String description,
    BigDecimal refundAmount,
    boolean deleted,
    LocalDateTime createdAt) {

  public boolean isExpense() {
    return key.type() == CardRecordType.EXPENSE;
  }

  /** 이 줄로 새로 만들 기록. */
  public static LedgerRecord createdBy(CardLine line) {
    boolean installment = line.isInstallment();
    return new LedgerRecord(
        RecordKey.createdBy(line),
        installment ? null : line.facts().date(),
        installment ? line.startMonth() : null,
        line.installmentMonths(),
        line.facts().amount(),
        RecordText.of(line),
        BigDecimal.ZERO,
        false,
        null);
  }

  /** 지웠거나 전액을 환급받아 더 처리할 것이 없다. */
  boolean isSettled() {
    return deleted || refundAmount.compareTo(amount) == 0;
  }
}
