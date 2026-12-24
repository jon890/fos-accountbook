package com.bifos.accountbook.cardimport.application.dto;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 카드사 화면에서 읽은 한 줄.
 *
 * <p>Bean Validation 을 붙이지 않는다. 그 오류 응답과 로그에는 거절한 값이 그대로 들어가, 잘못 넣은 카드 번호가 남는다. 규칙은 {@code
 * CardTransactionRequestParser} 가 값 없이 알린다.
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CardTransactionLine {

  private BigDecimal rowIndex;
  private String kind;
  private String approvalNumber;
  private String date;
  private String time;
  private BigDecimal amount;
  private ForeignAmountRequest foreignAmount;
  private String merchant;
  private String cardRef;
  private BigDecimal installmentMonths;
  private String firstPaymentMonth;
  private String categoryUuid;
  private String paymentMethodName;
  private Boolean uncertain;

  @Getter
  @NoArgsConstructor
  @AllArgsConstructor
  public static class ForeignAmountRequest {
    private String currency;
    private BigDecimal amount;
  }
}
