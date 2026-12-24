package com.bifos.accountbook.cardimport.application.classification;

import static com.bifos.accountbook.cardimport.application.classification.CancellationStatus.ALREADY_HANDLED;
import static com.bifos.accountbook.cardimport.application.classification.CancellationStatus.CONFIRM_DELETE;
import static com.bifos.accountbook.cardimport.application.classification.CancellationStatus.CONFIRM_ORIGINAL;
import static com.bifos.accountbook.cardimport.application.classification.CancellationStatus.CONFIRM_REFUND;
import static com.bifos.accountbook.cardimport.application.classification.CancellationStatus.NOT_RECORDED;
import static com.bifos.accountbook.cardimport.application.classification.CancellationStatus.PURCHASE_PENDING;
import static com.bifos.accountbook.cardimport.application.classification.CardBook.cancellation;
import static com.bifos.accountbook.cardimport.application.classification.CardBook.close;
import static com.bifos.accountbook.cardimport.application.classification.CardBook.purchase;
import static org.assertj.core.api.Assertions.assertThat;

import com.bifos.accountbook.cardimport.application.classification.CardBook.Line;
import com.bifos.accountbook.cardimport.application.classification.CardBook.Result;
import com.bifos.accountbook.cardimport.application.classification.Outcome.Asked;
import com.bifos.accountbook.cardimport.application.classification.Outcome.Cancelled;
import com.bifos.accountbook.cardimport.application.classification.Outcome.New;
import com.bifos.accountbook.cardimport.application.classification.Outcome.Registered;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

@DisplayName("카드 취소의 분류")
class CancellationClassificationTest {

  private static final String APPROVAL = "11112222";

  private final CardBook book = new CardBook();

  @Nested
  @DisplayName("원래 기록과 상태")
  class Status {

    @Test
    @DisplayName("저장한 구매의 전액 취소는 삭제를, 일부 취소는 환급을 확인하게 한다")
    void deleteOrRefund() {
      RecordKey record =
          book.register(purchase(1).approval(APPROVAL).on("2026-12-20").won(50000)).created(1);

      assertCancelled(
          book.preview(cancellation(1).approval(APPROVAL).won(50000)),
          1,
          CONFIRM_DELETE,
          50000,
          record);
      assertCancelled(
          book.preview(cancellation(1).approval(APPROVAL).won(30000)),
          1,
          CONFIRM_REFUND,
          30000,
          record);
    }

    @Test
    @DisplayName("같은 구매를 두 번에 나눠 부분 취소하면 두 금액을 합쳐 비교한다")
    void sumsPartialCancellations() {
      RecordKey record =
          book.register(purchase(1).approval(APPROVAL).on("2026-12-20").won(10000)).created(1);

      Result result =
          book.preview(
              cancellation(1).approval(APPROVAL).won(4000),
              cancellation(2).approval(APPROVAL).won(6000));

      assertCancelled(result, 1, CONFIRM_DELETE, 10000, record);
      assertCancelled(result, 2, CONFIRM_DELETE, 10000, record);
    }

    @Test
    @DisplayName("기록을 지웠거나 전액 환급이 적혀 있으면 처리됐다고 준다")
    void settledRecord() {
      Result saved =
          book.register(
              purchase(1).approval(APPROVAL).on("2026-12-20"),
              purchase(2).approval("33334444").on("2026-12-10"));
      book.delete(saved.created(1));
      book.refund(saved.created(2), 4500);

      Result result =
          book.preview(cancellation(1).approval(APPROVAL), cancellation(2).approval("33334444"));

      assertThat(cancelled(result, 1).status()).isEqualTo(ALREADY_HANDLED);
      assertThat(cancelled(result, 2).status()).isEqualTo(ALREADY_HANDLED);
    }

    @Test
    @DisplayName("후보가 없으면 기록되지 않은 취소다")
    void notRecorded() {
      book.expense("2026-12-20", 4500, "예시마트");
      book.expense("2026-09-20", 4500, "예시카페");

      assertCancelled(book.preview(cancellation(1)), 1, NOT_RECORDED, 0);
    }

    @Test
    @DisplayName("승인번호가 같은 구매가 여럿이면 취소일 전의 가장 최근 구매를 고른다")
    void latestPurchase() {
      book.register(purchase(1).approval(APPROVAL).on("2026-10-01"));
      RecordKey latest = book.register(purchase(1).approval(APPROVAL).on("2026-12-20")).created(1);
      book.register(purchase(1).approval(APPROVAL).on("2026-12-25"));

      assertCancelled(
          book.preview(cancellation(1).approval(APPROVAL)), 1, CONFIRM_DELETE, 4500, latest);
    }

    @Test
    @DisplayName("승인번호가 다른 지출만 있으면 바로 환급을 권하지 않고 원래 기록을 묻는다")
    void otherApproval() {
      RecordKey record =
          book.register(purchase(1).approval("33334444").on("2026-12-20").won(50000)).created(1);

      assertCancelled(
          book.preview(cancellation(1).approval(APPROVAL).won(30000)),
          1,
          CONFIRM_ORIGINAL,
          0,
          record);
    }

    @Test
    @DisplayName("이름이 비슷한 기록이 여럿이면 어느 기록의 취소인지 묻는다")
    void severalCandidates() {
      RecordKey first = book.expense("2026-12-10", 9000, "예시카페");
      RecordKey second = book.expense("2026-12-20", 8000, "예시카페 강남");

      assertCancelled(book.preview(cancellation(1)), 1, CONFIRM_ORIGINAL, 0, first, second);
    }

    @Test
    @DisplayName("할부의 취소는 첫 결제 월이 가까운 할부를 찾는다")
    void installment() {
      RecordKey record = book.installment("2027-01", 3, 600000, "예시가전");
      book.installment("2026-08", 3, 600000, "예시가전");

      assertCancelled(
          book.preview(cancellation(1).merchant("예시가전").won(600000)),
          1,
          CONFIRM_DELETE,
          600000,
          record);
    }

    @Test
    @DisplayName("이 요청에서 새로 저장하는 구매의 부분 취소는 그 구매를 가리킨다")
    void purchaseInSameRequest() {
      Result result =
          book.preview(
              purchase(1).approval(APPROVAL).on("2026-12-20").won(10000),
              cancellation(2).approval(APPROVAL).won(3000));

      Cancelled outcome = cancelled(result, 2);
      assertThat(outcome.status()).isEqualTo(CONFIRM_REFUND);
      assertThat(outcome.candidates())
          .singleElement()
          .satisfies(key -> assertThat(key.newRowIndex()).isEqualTo(1));
    }

    @Test
    @DisplayName("구매만 나중에 읽어 저장됐으면 취소를 읽을 때 삭제를 묻는다")
    void purchaseSavedLater() {
      Line cancel = cancellation(2).approval(APPROVAL);
      book.register(purchase(1).approval(APPROVAL).on("2026-12-20"), cancel);
      RecordKey record = book.register(purchase(1).approval(APPROVAL).on("2026-12-20")).created(1);

      assertCancelled(book.preview(cancel), 2, CONFIRM_DELETE, 4500, record);
    }

    @Test
    @DisplayName("구매가 답을 기다리는 동안 그 취소를 다른 지출의 환급으로 권하지 않고 끝내지도 않는다")
    void purchasePending() {
      book.expense("2026-12-20", 4500, "점심");
      book.expense("2026-12-21", 4500, "저녁");
      book.expense("2026-12-01", 9000, "예시카페");
      Line[] lines = {purchase(1).on("2026-12-20"), cancellation(2).approval(APPROVAL)};

      Result result = book.register(Map.of(2, close(null)), lines);

      assertThat(result.of(1)).isInstanceOf(Asked.class);
      assertCancelled(result, 2, PURCHASE_PENDING, 0);
      assertThat(book.closedCount()).isZero();
    }

    @Test
    @DisplayName("지웠거나 전액 환급한 구매와 금액이 같은 부분 취소는 남아 있는 지출의 취소인지 묻는다")
    void settledPurchaseWithSameAmount() {
      RecordKey deleted = book.register(purchase(1).on("2026-12-10")).created(1);
      book.delete(deleted);
      RecordKey remaining = book.expense("2026-12-20", 9000, "예시카페");

      assertCancelled(book.preview(cancellation(1)), 1, CONFIRM_ORIGINAL, 0, deleted, remaining);
    }

    @Test
    @DisplayName("직접 적었다가 지운 지출만 찾으면 다른 지출의 취소일 수 있어 묻는다")
    void deletedManualExpense() {
      RecordKey deleted = book.expense("2026-12-20", 4500, "예시카페");
      book.delete(deleted);

      assertCancelled(book.preview(cancellation(1)), 1, CONFIRM_ORIGINAL, 0, deleted);
      assertCancelled(book.preview(cancellation(1).won(4000)), 1, NOT_RECORDED, 0);
    }
  }

  @Nested
  @DisplayName("끝낸 취소")
  class Closed {

    @Test
    @DisplayName("환급을 적고 끝낸 부분 취소는 승인번호나 시각이 빠진 화면에서 읽어도 다시 묻지 않는다")
    void doesNotAskAgain() {
      RecordKey record =
          book.register(purchase(1).approval(APPROVAL).on("2026-12-20").won(50000)).created(1);
      Line cancel = cancellation(1).approval(APPROVAL).won(30000).at("10:05").card("1234");
      book.refund(record, 30000);
      Result closed = book.register(Map.of(1, close(record)), cancel);

      assertCancelled(closed, 1, ALREADY_HANDLED, 0);
      assertCancelled(book.preview(cancel), 1, ALREADY_HANDLED, 0);
      assertCancelled(book.preview(cancellation(1).won(30000)), 1, ALREADY_HANDLED, 0);
      assertCancelled(
          book.preview(cancellation(1).won(30000).at("10:05").card("**34")), 1, ALREADY_HANDLED, 0);
      assertCancelled(
          book.preview(cancellation(1).won(30000).at("18:00")), 1, CONFIRM_REFUND, 30000, record);
    }

    @Test
    @DisplayName("이미 끝낸 취소를 다시 끝내도 저장이 늘지 않는다")
    void closingTwice() {
      RecordKey record = book.expense("2026-12-20", 9000, "예시카페");
      book.register(Map.of(1, close(record)), cancellation(1));

      Result again = book.register(Map.of(1, close(record)), cancellation(1));

      assertCancelled(again, 1, ALREADY_HANDLED, 0);
      assertThat(again.closings()).isEmpty();
      assertThat(book.closedCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("같은 날 같은 금액의 부분 취소 둘 가운데 하나만 끝냈으면 나머지 하나만 묻는다")
    void onlyOneOfTwoClosed() {
      RecordKey record =
          book.register(purchase(1).approval(APPROVAL).on("2026-12-20").won(20000)).created(1);
      Line[] both = {
        cancellation(1).approval(APPROVAL).won(5000), cancellation(2).approval(APPROVAL).won(5000)
      };
      book.register(Map.of(1, close(record)), both);

      Result result = book.preview(both);

      assertCancelled(result, 1, ALREADY_HANDLED, 0);
      assertCancelled(result, 2, CONFIRM_REFUND, 5000, record);
    }

    @Test
    @DisplayName("환급이나 삭제 뒤 끝냄을 저장하지 못했으면 다시 묻고 다른 지출의 환급을 바로 권하지 않는다")
    void closeWasNotSaved() {
      Result saved =
          book.register(
              purchase(1).approval(APPROVAL).on("2026-12-20").won(50000),
              purchase(2).on("2026-12-10"));
      book.expense("2026-12-15", 60000, "예시카페");
      book.refund(saved.created(1), 30000);
      book.delete(saved.created(2));

      assertCancelled(
          book.preview(cancellation(1).approval(APPROVAL).won(30000)),
          1,
          CONFIRM_REFUND,
          30000,
          saved.created(1));
      assertThat(cancelled(book.preview(cancellation(1)), 1).status()).isEqualTo(CONFIRM_ORIGINAL);
    }

    @Test
    @DisplayName("같은 금액 구매 두 건이 같은 날 취소됐고 첫 취소만 끝냈으면 승인번호 화면에서 둘째 취소를 알린다")
    void secondPurchaseCancelledSameDay() {
      Result saved =
          book.register(
              purchase(1).approval(APPROVAL).on("2026-12-20"),
              purchase(2).approval("33334444").on("2026-12-21"));
      book.delete(saved.created(1));
      book.register(Map.of(1, close(saved.created(1))), cancellation(1));

      Result result =
          book.preview(cancellation(1).approval(APPROVAL), cancellation(2).approval("33334444"));

      assertCancelled(result, 1, ALREADY_HANDLED, 0);
      assertCancelled(result, 2, CONFIRM_DELETE, 4500, saved.created(2));
    }

    @Test
    @DisplayName("취소를 끝낸 뒤 다시 산 거래는 승인번호가 다르면 새로 넣고 취소를 다시 묻지 않는다")
    void boughtAgainWithApproval() {
      RecordKey old = book.register(purchase(1).approval(APPROVAL)).created(1);
      book.delete(old);
      Line cancel = cancellation(9).approval(APPROVAL);
      book.register(Map.of(9, close(old)), cancel);

      Result result = book.register(purchase(2).approval("33334444"), cancel);

      assertThat(result.of(2)).isEqualTo(new New());
      assertCancelled(result, 9, ALREADY_HANDLED, 0);
    }

    @Test
    @DisplayName("승인번호 없이 다시 산 거래는 새로 넣고 어느 구매의 취소인지 한 번만 다시 묻는다")
    void boughtAgainWithoutApproval() {
      RecordKey old = book.register(purchase(1).at("09:00")).created(1);
      book.delete(old);
      Line cancel = cancellation(9).at("10:00");
      book.register(Map.of(9, close(old)), cancel);
      Line[] lines = {purchase(1).at("09:00"), purchase(2).at("18:00"), cancel};

      Result result = book.register(lines);
      RecordKey bought = result.created(2);

      assertThat(result.of(2)).isEqualTo(new New());
      assertThat(cancelled(result, 9).status()).isEqualTo(CONFIRM_ORIGINAL);
      assertCancelled(book.preview(lines), 9, CONFIRM_ORIGINAL, 0, old, bought);
      book.register(Map.of(9, close(old)), lines);
      assertCancelled(book.preview(lines), 9, ALREADY_HANDLED, 0);
      assertThat(book.closedCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("전액 취소를 끝낸 뒤 승인번호 없는 구매를 처음 읽으면 넣고 다시 물으며, 답하면 더 묻지 않는다")
    void purchaseWithoutApprovalAppears() {
      RecordKey manual = book.expense("2026-12-10", 4500, "예시카페");
      book.delete(manual);
      Line cancel = cancellation(9).approval(APPROVAL);
      book.register(Map.of(9, close(manual)), cancel);
      Line[] lines = {purchase(1).on("2026-12-20"), cancel};

      Result result = book.register(lines);
      RecordKey created = result.created(1);

      assertThat(result.of(1)).isEqualTo(new New());
      assertThat(cancelled(result, 9).status()).isEqualTo(CONFIRM_ORIGINAL);
      book.delete(created);
      book.register(Map.of(9, close(created)), lines);
      assertCancelled(book.preview(lines), 9, ALREADY_HANDLED, 0);
    }

    @Test
    @DisplayName("구매를 저장하는 요청에서 취소도 함께 끝내면 다음부터 그 구매로 다시 묻지 않는다")
    void closedWithNewPurchase() {
      RecordKey other = book.expense("2026-12-10", 9000, "예시카페");
      Line cancel = cancellation(9).approval(APPROVAL);
      book.register(Map.of(9, close(other)), cancel);
      Line[] lines = {purchase(1).on("2026-12-20"), cancel};

      Result result = book.register(Map.of(9, close(other)), lines);

      assertThat(result.of(1)).isEqualTo(new New());
      assertCancelled(result, 9, ALREADY_HANDLED, 0);
      assertCancelled(book.preview(lines), 9, ALREADY_HANDLED, 0);
    }

    @Test
    @DisplayName("부분 취소를 끝낸 뒤 승인번호가 같은 구매를 처음 읽으면 구매를 넣고 그 취소를 다시 묻는다")
    void originalPurchaseAppears() {
      RecordKey guessed = book.expense("2026-12-10", 60000, "예시카페");
      Line cancel = cancellation(9).approval(APPROVAL).won(30000);
      book.register(Map.of(9, close(guessed)), cancel);

      Result result =
          book.register(purchase(1).approval(APPROVAL).on("2026-12-20").won(50000), cancel);

      assertThat(result.of(1)).isEqualTo(new New());
      assertThat(cancelled(result, 9).status()).isEqualTo(CONFIRM_ORIGINAL);
      assertThat(cancelled(result, 9).candidates()).contains(guessed).hasSize(2);
    }

    @Test
    @DisplayName("부분 취소 두 건 때문에 지운 지출로 두 취소를 끝내면 다음부터 묻지 않는다")
    void deletedByTwoPartials() {
      RecordKey expense = book.expense("2026-12-20", 10000, "예시카페");
      book.delete(expense);
      Line[] both = {cancellation(1).won(4000), cancellation(2).won(6000)};
      assertCancelled(book.preview(both), 1, NOT_RECORDED, 0);

      book.register(Map.of(1, close(expense), 2, close(expense)), both);

      assertThat(book.closedCount()).isEqualTo(2);
      assertCancelled(book.preview(both), 1, ALREADY_HANDLED, 0);
      assertCancelled(book.preview(both), 2, ALREADY_HANDLED, 0);
    }

    @Test
    @DisplayName("후보도 고른 기록도 없는 취소는 끝냈다고 해도 저장하지 않는다")
    void nothingToRemember() {
      Result result = book.register(Map.of(1, close(null)), cancellation(1));

      assertCancelled(result, 1, NOT_RECORDED, 0);
      assertThat(book.closedCount()).isZero();
    }

    @Test
    @DisplayName("후보가 아니라고 답하면 다시 묻지 않고, 그 지출의 실제 구매는 나중에 그 지출에 연결된다")
    void rejectedCandidate() {
      RecordKey expense = book.expense("2026-12-20", 9000, "예시카페");
      Line cancel = cancellation(1).approval(APPROVAL).at("10:05");
      assertCancelled(book.preview(cancel), 1, CONFIRM_REFUND, 4500, expense);

      book.register(Map.of(1, close(null)), cancel);

      assertCancelled(book.preview(cancel), 1, ALREADY_HANDLED, 0);
      assertThat(book.register(purchase(1).approval("33334444").on("2026-12-20").won(9000)).of(1))
          .isEqualTo(new Registered(MatchedBy.LINKED, expense, false));
      assertCancelled(book.preview(cancel), 1, ALREADY_HANDLED, 0);
    }

    @Test
    @DisplayName("후보가 아니라고 답한 취소는 시각이 한쪽에만 있는 화면에서도 묻지 않고, 뒤에 만든 지출이 있으면 묻는다")
    void rejectedCandidateOnOtherScreen() {
      book.expense("2026-12-20", 4500, "예시카페");
      book.register(Map.of(1, close(null)), cancellation(1));

      assertCancelled(book.preview(cancellation(1).at("10:05")), 1, ALREADY_HANDLED, 0);

      book.expense("2026-12-22", 4500, "예시카페");
      assertThat(cancelled(book.preview(cancellation(1).at("10:05")), 1).status())
          .isEqualTo(CONFIRM_ORIGINAL);
    }

    @Test
    @DisplayName("승인번호 없는 두 화면을 번갈아 읽고 한쪽에만 시각이 있어도 끝낸 취소를 다시 묻지 않는다")
    void alternatingScreens() {
      Line[] plain = {purchase(1).on("2026-12-20").won(9000), cancellation(2)};
      Line[] timed = {
        purchase(1).on("2026-12-20").won(9000).at("09:00"), cancellation(2).at("10:05")
      };
      RecordKey record = book.register(plain).created(1);
      book.register(Map.of(2, close(record)), plain);

      assertCancelled(book.register(timed), 2, ALREADY_HANDLED, 0);
      assertCancelled(book.register(plain), 2, ALREADY_HANDLED, 0);
      assertCancelled(book.register(timed), 2, ALREADY_HANDLED, 0);
      assertThat(book.recordCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("끝낸 취소가 있는 가게에서 새 구매와 그 취소를 처음 함께 읽어도 끝낸 것으로 보지 않는다")
    void newPurchaseAndCancellation() {
      RecordKey old = book.expense("2026-12-20", 4500, "예시카페");
      book.delete(old);
      book.register(Map.of(1, close(old)), cancellation(1));

      Result result = book.preview(purchase(1).at("09:00"), cancellation(2).at("10:05"));

      assertThat(result.of(1)).isEqualTo(new New());
      assertThat(cancelled(result, 2).status()).isNotEqualTo(ALREADY_HANDLED);
    }

    @Test
    @DisplayName("한 지출의 취소 두 건 가운데 하나만 끝냈으면 남은 금액만 합친다")
    void sumsOnlyOpenCancellations() {
      RecordKey record =
          book.register(purchase(1).approval(APPROVAL).on("2026-12-20").won(20000)).created(1);
      Line[] both = {
        cancellation(1).approval(APPROVAL).won(5000), cancellation(2).approval(APPROVAL).won(7000)
      };
      assertCancelled(book.preview(both), 1, CONFIRM_REFUND, 12000, record);

      book.register(Map.of(1, close(record)), both);

      assertCancelled(book.preview(both), 2, CONFIRM_REFUND, 7000, record);
    }

    @Test
    @DisplayName("끝낸 취소에 승인번호가 없어도 짝이 된 줄로 구매를 빼고 처리됨으로 준다")
    void fullCancellationThroughPairedLine() {
      RecordKey expense = book.expense("2026-12-01", 4500, "예시카페");
      book.delete(expense);
      book.register(Map.of(1, close(expense)), cancellation(1).at("10:05"));

      Result result =
          book.preview(
              purchase(1).approval(APPROVAL).on("2026-12-20"),
              cancellation(2).approval(APPROVAL).at("10:05"));

      assertCancelled(result, 1, ALREADY_HANDLED, 0);
      assertCancelled(result, 2, ALREADY_HANDLED, 0);
    }

    @Test
    @DisplayName("같은 취소를 다른 화면에서 다시 끝내면 행을 더하지 않고 번호와 빈 값을 채운다")
    void mergesSameCancellation() {
      RecordKey first = book.expense("2026-12-10", 9000, "예시카페");
      RecordKey second = book.expense("2026-12-20", 8000, "예시카페");
      book.register(Map.of(1, close(first)), cancellation(1));
      Line detailed = cancellation(1).at("10:05").approval(APPROVAL);
      assertCancelled(book.preview(detailed), 1, CONFIRM_ORIGINAL, 0, first, second);

      Result result = book.register(Map.of(1, close(first)), detailed);

      assertThat(result.closings())
          .singleElement()
          .satisfies(closing -> assertThat(closing.renumbers()).isTrue());
      assertThat(book.closedCount()).isEqualTo(1);
      assertCancelled(book.preview(detailed), 1, ALREADY_HANDLED, 0);
    }
  }

  private static Cancelled cancelled(Result result, int rowIndex) {
    return (Cancelled) result.of(rowIndex);
  }

  private static void assertCancelled(
      Result result,
      int rowIndex,
      CancellationStatus status,
      long cancelTotal,
      RecordKey... candidates) {
    Cancelled outcome = cancelled(result, rowIndex);
    assertThat(outcome.status()).isEqualTo(status);
    assertThat(outcome.cancelTotal()).isEqualByComparingTo(String.valueOf(cancelTotal));
    assertThat(outcome.candidates()).isEqualTo(List.of(candidates));
  }
}
