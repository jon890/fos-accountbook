package com.bifos.accountbook.cardimport.application.dto;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 카드 거래 등록 요청. 미리보기의 값에 사용자의 답을 더한다. */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class RegisterCardTransactionsRequest {

  private String cardCompany;
  private List<CardTransactionLine> transactions;
  private List<ResolutionRequest> resolutions;

  /** 거래 하나에 대한 사용자의 답. */
  @Getter
  @Builder
  @NoArgsConstructor
  @AllArgsConstructor
  public static class ResolutionRequest {
    private String transactionNumber;
    private String action;
    private String recordType;
    private String recordUuid;
    private Boolean confirmed;
  }
}
