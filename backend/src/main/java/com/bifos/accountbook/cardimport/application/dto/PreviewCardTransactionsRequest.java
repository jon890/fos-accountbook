package com.bifos.accountbook.cardimport.application.dto;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 카드 거래 미리보기 요청. */
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class PreviewCardTransactionsRequest {

  private String cardCompany;
  private List<CardTransactionLine> transactions;
}
