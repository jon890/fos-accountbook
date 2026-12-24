package com.bifos.accountbook.cardimport.application.classification;

/**
 * 거래 하나에 대한 사용자의 답.
 *
 * @param record 연결할 기록이나 취소한 구매의 기록. 없으면 null
 */
public record Resolution(Action action, RecordKey record) {

  public enum Action {
    /** 새 구매다. */
    CREATE,
    /** 이 기록과 같은 구매다. */
    LINK,
    /** 취소의 처리를 마쳤거나 그대로 둔다. */
    CLOSE
  }
}
