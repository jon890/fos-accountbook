package com.bifos.accountbook.cardimport.application.classification;

import java.math.BigDecimal;
import java.util.List;

/** 한 줄의 분류 결과. 모든 줄은 결과를 하나만 갖는다. */
public sealed interface Outcome {

  /** 새로 저장할 구매. */
  record New() implements Outcome {}

  /**
   * 이미 있는 기록의 구매.
   *
   * @param readsStoredCard 행을 더할 때, 저장된 카드 거래를 다르게 읽은 줄이면 참. 연결된 금액을 더할 때 뺀다
   */
  record Registered(MatchedBy matchedBy, RecordKey record, boolean readsStoredCard)
      implements Outcome {

    /** 거래 번호의 행을 새로 더해야 한다. */
    public boolean addsCard() {
      return matchedBy != MatchedBy.TRANSACTION_NUMBER;
    }
  }

  /**
   * 사용자에게 물을 구매.
   *
   * @param scheduled 정기 지출을 기다릴 때만 있고 그 밖에는 null
   */
  record Asked(AskReason reason, List<RecordKey> candidates, ScheduledExpense scheduled)
      implements Outcome {

    static Asked of(AskReason reason, List<RecordKey> candidates) {
      return new Asked(reason, candidates, null);
    }
  }

  /** 취소, 또는 전액 취소돼 넣지 않는 구매. */
  record Cancelled(CancellationStatus status, BigDecimal cancelTotal, List<RecordKey> candidates)
      implements Outcome {

    static Cancelled of(CancellationStatus status) {
      return new Cancelled(status, BigDecimal.ZERO, List.of());
    }
  }

  record Skipped(SkipReason reason) implements Outcome {}
}
