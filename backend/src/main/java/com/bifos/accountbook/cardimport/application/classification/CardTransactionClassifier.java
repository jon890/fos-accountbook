package com.bifos.accountbook.cardimport.application.classification;

import com.bifos.accountbook.cardimport.application.classification.Classification.ClassifiedLine;
import com.bifos.accountbook.cardimport.application.classification.Outcome.Skipped;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 화면에서 읽은 줄을 저장된 기록과 대조해 분류한다. DB 를 모르며, 미리보기와 등록이 함께 쓴다.
 *
 * <p>구매를 8번까지 정한 뒤 취소를 끝낸 취소와 짝짓고, 그 결과로 구매의 9번과 10번, 취소의 상태를 정한다.
 */
public final class CardTransactionClassifier {

  private CardTransactionClassifier() {}

  /**
   * @param lines 거래 번호를 붙인 줄
   * @param resolutions 거래 번호별 사용자의 답
   */
  public static Classification classify(
      List<CardLine> lines, Ledger ledger, Map<String, Resolution> resolutions) {
    List<CardLine> ordered =
        lines.stream().sorted(Comparator.comparingInt(CardLine::rowIndex)).toList();
    Map<CardLine, Outcome> outcomes = new HashMap<>();
    ordered.forEach(
        line -> {
          SkipReason reason = unreadableReason(line);
          if (reason != null) {
            outcomes.put(line, new Skipped(reason));
          }
        });
    PurchaseClassifier purchases =
        new PurchaseClassifier(ledger, resolutions, readable(ordered, outcomes, LineKind.PURCHASE));
    CancellationClassifier cancellations =
        new CancellationClassifier(
            ledger, resolutions, readable(ordered, outcomes, LineKind.CANCELLATION), purchases);
    purchases.classifyUntilScheduled();
    cancellations.classify();
    outcomes.putAll(purchases.outcomes());
    outcomes.putAll(cancellations.outcomes());
    return new Classification(
        ordered.stream().map(line -> new ClassifiedLine(line, outcomes.get(line))).toList(),
        cancellations.closings());
  }

  private static List<CardLine> readable(
      List<CardLine> lines, Map<CardLine, Outcome> unreadable, LineKind kind) {
    return lines.stream()
        .filter(line -> line.kind() == kind && !unreadable.containsKey(line))
        .toList();
  }

  private static SkipReason unreadableReason(CardLine line) {
    if (line.kind() == LineKind.CARD_BILL) {
      return SkipReason.CARD_BILL;
    }
    if (line.uncertain()) {
      return SkipReason.UNCERTAIN_READING;
    }
    return line.facts().amount() == null ? SkipReason.KRW_AMOUNT_MISSING : null;
  }
}
