package com.bifos.accountbook.cardimport.application.classification;

import static com.bifos.accountbook.cardimport.application.classification.CardBook.cancellation;
import static com.bifos.accountbook.cardimport.application.classification.CardBook.cardBill;
import static com.bifos.accountbook.cardimport.application.classification.CardBook.close;
import static com.bifos.accountbook.cardimport.application.classification.CardBook.create;
import static com.bifos.accountbook.cardimport.application.classification.CardBook.link;
import static com.bifos.accountbook.cardimport.application.classification.CardBook.purchase;
import static org.assertj.core.api.Assertions.assertThat;

import com.bifos.accountbook.cardimport.application.classification.CardBook.Result;
import com.bifos.accountbook.cardimport.application.classification.Outcome.Asked;
import com.bifos.accountbook.cardimport.application.classification.Outcome.Cancelled;
import com.bifos.accountbook.cardimport.application.classification.Outcome.New;
import com.bifos.accountbook.cardimport.application.classification.Outcome.Registered;
import com.bifos.accountbook.cardimport.application.classification.Outcome.Skipped;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

@DisplayName("카드 구매의 분류")
class PurchaseClassificationTest {

  private final CardBook book = new CardBook();

  @Nested
  @DisplayName("1번: 읽은 값과 겹친 줄")
  class Unreadable {

    @Test
    @DisplayName("카드 대금 출금, 확실하지 않은 줄, 원화가 없는 줄은 이유와 함께 제외한다")
    void skips() {
      Result result =
          book.preview(
              cardBill(1),
              purchase(2).uncertain(),
              purchase(3).withoutWon().foreign("USD", "12.34"),
              cancellation(4).uncertain());

      assertThat(result.of(1)).isEqualTo(new Skipped(SkipReason.CARD_BILL));
      assertThat(result.of(2)).isEqualTo(new Skipped(SkipReason.UNCERTAIN_READING));
      assertThat(result.of(3)).isEqualTo(new Skipped(SkipReason.KRW_AMOUNT_MISSING));
      assertThat(result.of(4)).isEqualTo(new Skipped(SkipReason.UNCERTAIN_READING));
    }

    @Test
    @DisplayName("승인번호와 승인일이 같고 카드가 맞는 구매는 카드 숫자가 더 보이는 줄만 남긴다")
    void keepsMostVisibleCard() {
      Result result =
          book.preview(
              purchase(1).approval("11112222"),
              purchase(2).approval("11112222").card("**34"),
              purchase(3).approval("11112222").card("1234"),
              purchase(4).approval("11112222").card("1234"));

      assertThat(result.of(3)).isEqualTo(new New());
      assertThat(List.of(result.of(1), result.of(2), result.of(4)))
          .containsOnly(new Skipped(SkipReason.DUPLICATE_ROW));
    }
  }

  @Nested
  @DisplayName("2번: 거래 번호")
  class SameNumber {

    @Test
    @DisplayName("같은 내역을 다시 가져오면 지운 기록이어도 이미 있음이다")
    void alreadyRegistered() {
      Result first = book.register(purchase(1).approval("11112222"), purchase(2).won(9000));
      book.delete(first.created(1));

      Result second = book.register(purchase(1).approval("11112222"), purchase(2).won(9000));

      assertThat(second.of(1)).isEqualTo(sameNumber(first.created(1)));
      assertThat(second.of(2)).isEqualTo(sameNumber(first.created(2)));
      assertThat(book.recordCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("화면의 일부만 읽었다가 전체를 읽으면 나머지만 새 거래다")
    void partialScreen() {
      Result first = book.register(purchase(1).at("09:00"));

      Result second =
          book.register(purchase(1).at("18:00"), purchase(2).at("09:00"), purchase(3).won(7000));

      assertThat(second.of(2)).isEqualTo(sameNumber(first.created(1)));
      assertThat(second.of(1)).isEqualTo(new New());
      assertThat(second.of(3)).isEqualTo(new New());
    }
  }

  @Nested
  @DisplayName("2-1번: 끝낸 전액 취소의 구매")
  class ClosedFullCancellation {

    @Test
    @DisplayName("취소가 요청에 있든 없든 구매를 넣지 않고 처리됨으로 준다")
    void skipsPurchase() {
      RecordKey expense = book.expense("2026-12-20", 4500, "예시카페");
      book.register(
          Map.of(1, close(expense)), cancellation(1).approval("11112222").on("2026-12-22"));
      book.delete(expense);
      book.expense("2026-12-20", 4500, "다른 지출");

      Result alone = book.preview(purchase(1).approval("11112222").on("2026-12-20"));
      Result together =
          book.preview(
              purchase(1).approval("11112222").on("2026-12-20"),
              cancellation(2).approval("11112222").on("2026-12-22"));

      assertThat(alone.of(1)).isEqualTo(handled());
      assertThat(together.of(1)).isEqualTo(handled());
      assertThat(together.of(2)).isEqualTo(handled());
    }

    @Test
    @DisplayName("금액이 다르거나 90일이 지났거나 구매보다 앞선 취소는 그 구매를 빼지 않는다")
    void keepsOtherPurchases() {
      RecordKey expense = book.expense("2026-12-01", 9000, "예시카페");
      book.register(
          Map.of(1, close(expense)), cancellation(1).approval("11112222").on("2026-12-22"));

      assertThat(book.preview(purchase(1).approval("11112222").on("2026-12-21").won(4400)).of(1))
          .isEqualTo(new New());
      assertThat(book.preview(purchase(1).approval("11112222").on("2026-09-22")).of(1))
          .isEqualTo(new New());
      assertThat(book.preview(purchase(1).approval("11112222").on("2026-09-23")).of(1))
          .isEqualTo(handled());
      assertThat(book.preview(purchase(1).approval("11112222").on("2026-12-23")).of(1))
          .isEqualTo(new New());
    }
  }

  @Nested
  @DisplayName("3번: 사용자의 답")
  class Answers {

    @Test
    @DisplayName("다른 구매라고 답하면 새로 넣고 같은 구매라고 답하면 고른 기록에 연결한다")
    void createAndLink() {
      final RecordKey yesterday = book.expense("2026-12-23", 4500, "점심");
      book.expense("2026-12-24", 4500, "저녁");
      assertThat(book.preview(purchase(1)).of(1)).isInstanceOf(Asked.class);

      assertThat(book.register(Map.of(1, create()), purchase(1)).of(1)).isEqualTo(new New());
      Result linked =
          book.register(
              Map.of(1, link(yesterday)), purchase(1).at("09:00").won(4500).approval("1111"));
      assertThat(linked.of(1)).isEqualTo(linked(yesterday));
      assertThat(book.record(yesterday).description()).isEqualTo("점심");
    }

    @Test
    @DisplayName("고른 지출이 그 사이 지워졌고 카드 거래가 연결된 적이 없으면 저장하지 않고 다시 묻는다")
    void deletedBeforeAnswer() {
      RecordKey expense = book.expense("2026-12-24", 4500, "점심");
      book.delete(expense);

      Result result = book.register(Map.of(1, link(expense)), purchase(1));

      assertThat(result.of(1)).isEqualTo(asked(AskReason.RESOLUTION_FAILED));
      assertThat(book.cards()).isEmpty();
    }

    @Test
    @DisplayName("일시불 구매를 할부에 연결하라는 답은 쓸 수 없고 할부 구매는 지출에도 연결한다")
    void recordTypes() {
      RecordKey installment = book.installment("2027-01", 3, 600000, "예시가전");
      RecordKey expense = book.expense("2026-12-24", 600000, "예시가전");

      assertThat(book.preview(purchase(1).won(1)).of(1)).isEqualTo(new New());
      assertThat(book.register(Map.of(1, link(installment)), purchase(1).won(100)).of(1))
          .isEqualTo(asked(AskReason.RESOLUTION_FAILED));
      assertThat(
              book.register(
                      Map.of(1, link(expense)), purchase(1).won(600000).merchant("예시가전").months(3))
                  .of(1))
          .isEqualTo(linked(expense));
    }

    @Test
    @DisplayName("지운 구매를 이름이 다른 화면에서 읽고 같은 구매라고 답하면 되살리지 않고 다음부터 묻지 않는다")
    void deletedButLinked() {
      Result first = book.register(purchase(1).approval("11112222"));
      RecordKey deleted = first.created(1);
      book.delete(deleted);
      assertThat(book.preview(purchase(1).merchant("다른이름")).of(1))
          .isEqualTo(asked(AskReason.MERCHANT_DIFFERS, deleted));

      Result answered = book.register(Map.of(1, link(deleted)), purchase(1).merchant("다른이름"));

      assertThat(answered.of(1)).isEqualTo(new Registered(MatchedBy.LINKED, deleted, true));
      assertThat(book.record(deleted).deleted()).isTrue();
      assertThat(book.preview(purchase(1).merchant("다른이름")).of(1)).isEqualTo(sameNumber(deleted));
    }
  }

  @Nested
  @DisplayName("4번: 다르게 읽은 거래")
  class ReadDifferently {

    @Test
    @DisplayName("승인번호 없이 가져온 거래는 메모와 날짜를 고쳤어도 승인번호가 보이는 화면에서 한 건이다")
    void approvalAppears() {
      RecordKey record = book.register(purchase(1)).created(1);
      book.edit(record, "2026-12-10", "고친 메모");

      Result result = book.register(purchase(1).approval("11112222").at("13:12").card("1234"));

      assertThat(result.of(1)).isEqualTo(otherReading(record));
      assertThat(book.recordCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("시각이 없던 거래와 가려진 카드의 거래를 다른 화면에서 읽어도 한 건이다")
    void timeAndCardAppear() {
      RecordKey record = book.register(purchase(1).card("**34")).created(1);

      assertThat(book.register(purchase(1).card("1234").at("13:12")).of(1))
          .isEqualTo(otherReading(record));
    }

    @Test
    @DisplayName("승인번호와 승인일이 같고 카드가 다르면 묻고, 승인일이 다르면 다른 거래다")
    void cardDiffers() {
      RecordKey record = book.register(purchase(1).approval("11112222").card("1234")).created(1);

      assertThat(book.preview(purchase(1).approval("11112222").card("9999")).of(1))
          .isEqualTo(asked(AskReason.CARD_DIFFERS, record));
      assertThat(book.preview(purchase(1).approval("11112222").card("**34")).of(1))
          .isEqualTo(otherReading(record));
      assertThat(book.preview(purchase(1).approval("11112222").card("9999").on("2026-12-20")).of(1))
          .isEqualTo(new New());
    }

    @Test
    @DisplayName("같은 날 같은 금액이고 가맹점이 다르며 시각을 모르면 묻고, 시각이 다르면 다른 거래다")
    void merchantDiffers() {
      RecordKey record = book.register(purchase(1).at("09:00")).created(1);

      assertThat(book.preview(purchase(1).merchant("예시마트")).of(1))
          .isEqualTo(asked(AskReason.MERCHANT_DIFFERS, record));
      assertThat(book.preview(purchase(1).at("18:00")).of(1)).isEqualTo(new New());
    }

    @Test
    @DisplayName("같은 가게에서 두 번 샀고 승인번호가 다르면 첫 거래를 두 화면에서 읽은 뒤에도 둘째 거래가 들어간다")
    void secondPurchaseWithOtherApproval() {
      RecordKey record = book.register(purchase(1)).created(1);
      book.register(purchase(1).approval("11112222"));

      Result result =
          book.register(purchase(1).approval("11112222"), purchase(2).approval("33334444"));

      assertThat(result.of(1)).isEqualTo(sameNumber(record));
      assertThat(result.of(2)).isEqualTo(new New());
    }

    @Test
    @DisplayName("맞는 기록이 여럿이거나, 두 줄이 한 기록을 가리키거나, 시각이 다른 행이 있으면 묻는다")
    void severalRecords() {
      Result first = book.register(purchase(1).at("09:00"), purchase(2).at("18:00"));
      assertThat(book.preview(purchase(1)).of(1))
          .isEqualTo(asked(AskReason.SEVERAL_RECORDS, first.created(1), first.created(2)));

      CardBook other = new CardBook();
      RecordKey single = other.register(purchase(1)).created(1);
      Result overlapped =
          other.preview(purchase(1).approval("11112222"), purchase(2).approval("33334444"));
      assertThat(overlapped.of(1)).isEqualTo(asked(AskReason.SEVERAL_RECORDS, single));
      assertThat(overlapped.of(2)).isEqualTo(asked(AskReason.SEVERAL_RECORDS, single));

      other.register(purchase(1).at("09:00"));
      assertThat(other.preview(purchase(1).at("18:00").approval("11112222")).of(1))
          .isEqualTo(asked(AskReason.SEVERAL_RECORDS, single));
    }

    @Test
    @DisplayName("해외 결제의 원화가 나중에 달라져도 새로 넣지 않고, 국내 결제로 읽히면 묻는다")
    void exchangedAmount() {
      Result first = book.register(purchase(1).won(17000).foreign("USD", "12.34"));
      RecordKey record = first.created(1);

      assertThat(book.preview(purchase(1).won(17300).foreign("USD", "12.340")).of(1))
          .isEqualTo(sameNumber(record));
      assertThat(
              book.preview(purchase(1).won(17300).foreign("USD", "12.34").approval("1111")).of(1))
          .isEqualTo(otherReading(record));
      assertThat(book.preview(purchase(1).won(17300)).of(1))
          .isEqualTo(asked(AskReason.AMOUNT_DIFFERS, record));
    }
  }

  @Nested
  @DisplayName("5번: 되풀이된 줄")
  class Repeated {

    @Test
    @DisplayName("모든 값이 같은 둘째 줄은 묻고, 첫 줄이 저장돼 있으면 그 기록을 후보로 준다")
    void secondOrdinal() {
      Result first = book.register(purchase(1), purchase(2));
      assertThat(first.of(1)).isEqualTo(new New());
      assertThat(first.of(2)).isEqualTo(asked(AskReason.REPEATED_ROW));

      assertThat(book.preview(purchase(1), purchase(2)).of(2))
          .isEqualTo(asked(AskReason.REPEATED_ROW, first.created(1)));
    }

    @Test
    @DisplayName("승인번호가 한쪽에만 있는 같은 구매는 승인번호 없는 줄을 묻는다")
    void withoutApproval() {
      Result result = book.preview(purchase(1).at("13:12"), purchase(2).approval("11112222"));

      assertThat(result.of(1)).isEqualTo(asked(AskReason.REPEATED_ROW));
      assertThat(result.of(2)).isEqualTo(new New());
    }

    @Test
    @DisplayName("승인번호 없는 줄이 사용자의 답으로 끝났으면 승인번호 있는 줄을 묻는다")
    void counterpartIsAnswered() {
      RecordKey expense = book.expense("2026-12-24", 4500, "점심");

      Result result = book.preview(purchase(1), purchase(2).approval("11112222"));
      assertThat(result.of(1)).isEqualTo(asked(AskReason.REPEATED_ROW, expense));

      Result answered =
          book.register(Map.of(1, link(expense)), purchase(1), purchase(2).approval("11112222"));
      assertThat(answered.of(1)).isEqualTo(linked(expense));
      assertThat(answered.of(2)).isEqualTo(asked(AskReason.REPEATED_ROW, expense));
    }

    @Test
    @DisplayName("상대 구매가 전액 취소로 빠지고 시각이 같으면 함께 빠지고, 시각을 모르면 묻는다")
    void counterpartIsCancelled() {
      Result confirmed =
          book.preview(
              purchase(1).at("13:12"),
              purchase(2).at("13:12").approval("11112222"),
              cancellation(3).approval("11112222"));
      assertThat(confirmed.of(1)).isEqualTo(Cancelled.of(CancellationStatus.NOT_RECORDED));
      assertThat(confirmed.of(2)).isEqualTo(Cancelled.of(CancellationStatus.NOT_RECORDED));

      Result unknown =
          book.preview(
              purchase(1),
              purchase(2).at("13:12").approval("11112222"),
              cancellation(3).approval("11112222"));
      assertThat(unknown.of(1)).isEqualTo(asked(AskReason.REPEATED_ROW));
      assertThat(unknown.of(2)).isEqualTo(Cancelled.of(CancellationStatus.NOT_RECORDED));
    }
  }

  @Nested
  @DisplayName("6번: 직접 적은 지출")
  class Unlinked {

    @Test
    @DisplayName("하루 이내의 같은 금액 지출이 하나뿐이면 이름이 달라도 연결하고 다음부터 이미 있음이다")
    void links() {
      RecordKey expense = book.expense("2026-12-23", 4500, "점심");

      assertThat(book.register(purchase(1)).of(1)).isEqualTo(linked(expense));
      assertThat(book.register(purchase(1)).of(1)).isEqualTo(sameNumber(expense));
      assertThat(book.recordCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("이틀 떨어졌거나 지웠거나 금액이 다른 지출은 연결하지 않는다")
    void notCandidates() {
      book.expense("2026-12-22", 4500, "점심");
      book.expense("2026-12-24", 4400, "저녁");
      book.delete(book.expense("2026-12-24", 4500, "간식"));

      assertThat(book.preview(purchase(1)).of(1)).isEqualTo(new New());
    }

    @Test
    @DisplayName("환급을 적은 지출은 결제 금액으로 대조한다")
    void comparesGrossAmount() {
      RecordKey expense = book.expense("2026-12-24", 4500, "약국");
      book.refund(expense, 1000);

      assertThat(book.preview(purchase(1)).of(1)).isEqualTo(linked(expense));
    }

    @Test
    @DisplayName("같은 금액의 지출이 이틀에 걸쳐 두 건이면 묻는다")
    void severalRecords() {
      RecordKey first = book.expense("2026-12-23", 4500, "점심");
      RecordKey second = book.expense("2026-12-24", 4500, "저녁");

      assertThat(book.preview(purchase(1)).of(1))
          .isEqualTo(asked(AskReason.SEVERAL_RECORDS, first, second));
    }

    @Test
    @DisplayName("두 거래가 한 지출을 가리키면 둘 다 묻고, 하나만 연결한다고 답하면 다른 하나는 새 거래다")
    void severalTransactions() {
      RecordKey expense = book.expense("2026-12-24", 4500, "예시카페");

      Result result =
          book.preview(purchase(1).approval("11112222"), purchase(2).approval("33334444"));
      assertThat(result.of(1)).isEqualTo(asked(AskReason.SEVERAL_TRANSACTIONS, expense));
      assertThat(result.of(2)).isEqualTo(asked(AskReason.SEVERAL_TRANSACTIONS, expense));

      Result answered =
          book.register(
              Map.of(1, link(expense)),
              purchase(1).approval("11112222"),
              purchase(2).approval("33334444"));
      assertThat(answered.of(1)).isEqualTo(linked(expense));
      assertThat(answered.of(2)).isEqualTo(new New());
    }

    @Test
    @DisplayName("전액 환급하고 취소를 끝낸 지출은 승인번호가 다른 구매를 연결하지 않고, 모르면 묻는다")
    void closedCancellationRecord() {
      RecordKey expense = book.expense("2026-12-23", 4500, "예시카페");
      book.refund(expense, 4500);
      book.register(
          Map.of(1, close(expense)), cancellation(1).approval("11112222").on("2026-12-23"));

      assertThat(book.preview(purchase(1).approval("33334444")).of(1)).isEqualTo(new New());
      assertThat(book.preview(purchase(1)).of(1))
          .isEqualTo(asked(AskReason.SEVERAL_TRANSACTIONS, expense));
    }
  }

  @Nested
  @DisplayName("7번: 금액이 다른 지출")
  class AmountDiffers {

    @Test
    @DisplayName("이름이 비슷한 지출이 하루 이내에 있고 금액이 다르면 묻는다")
    void similarName() {
      RecordKey expense = book.expense("2026-12-23", 9000, "예시카페 커피");
      book.expense("2026-12-23", 9000, "예시마트");

      assertThat(book.preview(purchase(1)).of(1))
          .isEqualTo(asked(AskReason.AMOUNT_DIFFERS, expense));
    }

    @Test
    @DisplayName("두 결제를 합쳐 적은 지출에 하나만 연결했으면 나머지도 묻고, 둘 다 연결하면 이미 있음이다")
    void combinedExpense() {
      RecordKey expense = book.expense("2026-12-24", 10000, "예시카페");
      CardBook.Line[] both = {purchase(1).won(4000), purchase(2).won(6000)};

      Result partly = book.register(Map.of(1, link(expense)), both);
      assertThat(partly.of(1)).isEqualTo(linked(expense));
      assertThat(partly.of(2)).isEqualTo(asked(AskReason.AMOUNT_DIFFERS, expense));
      assertThat(book.preview(purchase(5).won(6000)).of(5))
          .isEqualTo(asked(AskReason.AMOUNT_DIFFERS, expense));

      book.register(Map.of(2, link(expense)), both);
      Result again = book.preview(both);
      assertThat(again.of(1)).isEqualTo(sameNumber(expense));
      assertThat(again.of(2)).isEqualTo(sameNumber(expense));
      assertThat(book.preview(purchase(1).won(3000)).of(1)).isEqualTo(new New());
    }

    @Test
    @DisplayName("연결한 결제를 다른 화면에서 다시 읽은 행은 연결된 금액에 두 번 넣지 않는다")
    void otherReadingIsNotCounted() {
      RecordKey expense = book.expense("2026-12-24", 10000, "예시카페");
      book.register(Map.of(1, link(expense)), purchase(1).won(5000).at("09:00"));
      book.register(purchase(1).won(5000).at("09:00").approval("11112222"));

      assertThat(book.preview(purchase(1).won(4000)).of(1))
          .isEqualTo(asked(AskReason.AMOUNT_DIFFERS, expense));
    }

    @Test
    @DisplayName("가져오기가 새로 만든 지출과는 금액이 다르면 비교하지 않는다")
    void createdByImport() {
      book.register(purchase(1).won(9000));

      assertThat(book.preview(purchase(1)).of(1)).isEqualTo(new New());
    }
  }

  @Nested
  @DisplayName("8번: 정기 지출")
  class Scheduled {

    @Test
    @DisplayName("예정일이 하루 이내이고 금액이 같거나 이름이 비슷하면 기다리게 한다")
    void nearSchedule() {
      book.scheduled("구독료", "2026-12-25", 4500, false);
      ScheduledExpense scheduled =
          new ScheduledExpense(
              "구독료",
              java.time.LocalDate.of(2026, 12, 25),
              java.math.BigDecimal.valueOf(4500),
              false);

      assertThat(book.preview(purchase(1)).of(1))
          .isEqualTo(new Asked(AskReason.RECURRING_SCHEDULED, List.of(), scheduled));
      assertThat(book.preview(purchase(1).won(5000).merchant("예시 구독료")).of(1))
          .isEqualTo(new Asked(AskReason.RECURRING_SCHEDULED, List.of(), scheduled));
      assertThat(book.preview(purchase(1).on("2026-12-23")).of(1)).isEqualTo(new New());
      assertThat(book.preview(purchase(1).won(5000)).of(1)).isEqualTo(new New());
    }

    @Test
    @DisplayName("확인을 기다리는 항목은 예정일과 관계없이 이름이 비슷하면 묻고, 금액만 같으면 묻지 않는다")
    void awaitingConfirmation() {
      book.scheduled("관리비", "2026-12-05", 210000, true);

      Outcome outcome = book.preview(purchase(1).won(230000).merchant("예시아파트 관리비")).of(1);
      assertThat(outcome).isInstanceOf(Asked.class);
      assertThat(((Asked) outcome).scheduled().awaitingConfirmation()).isTrue();
      assertThat(book.preview(purchase(1).won(210000).on("2026-12-05")).of(1)).isEqualTo(new New());
    }
  }

  @Nested
  @DisplayName("9번과 10번: 전액 취소된 구매와 새 거래")
  class CancelledTogether {

    @Test
    @DisplayName("승인번호가 같은 구매와 전액 취소를 함께 읽으면 둘 다 저장하지 않는다")
    void fullCancellation() {
      Result result =
          book.register(
              purchase(1).approval("11112222").on("2026-12-20"),
              cancellation(2).approval("11112222"));

      assertThat(result.of(1)).isEqualTo(Cancelled.of(CancellationStatus.NOT_RECORDED));
      assertThat(result.of(2)).isEqualTo(Cancelled.of(CancellationStatus.NOT_RECORDED));
      assertThat(book.recordCount()).isZero();
    }

    @Test
    @DisplayName("승인번호가 한쪽이라도 없으면 구매를 새로 넣고 취소는 그 지출을 가리킨다")
    void withoutApproval() {
      Result result =
          book.register(purchase(1).on("2026-12-20"), cancellation(2).approval("11112222"));

      assertThat(result.of(1)).isEqualTo(new New());
      assertThat(((Cancelled) result.of(2)).status()).isEqualTo(CancellationStatus.CONFIRM_DELETE);
    }

    @Test
    @DisplayName("부분 취소는 합이 구매 금액과 같아도 구매를 빼지 않는다")
    void partialCancellations() {
      Result result =
          book.preview(
              purchase(1).approval("11112222").won(10000),
              cancellation(2).approval("11112222").won(4000),
              cancellation(3).approval("11112222").won(6000));

      assertThat(result.of(1)).isEqualTo(new New());
    }
  }

  @Nested
  @DisplayName("할부 구매")
  class Installments {

    private CardBook.Line installment(int rowIndex) {
      return purchase(rowIndex).won(600000).merchant("예시가전").months(3);
    }

    @Test
    @DisplayName("대조할 기록이 없으면 새 할부로 넣고 다시 가져오면 이미 있음이다")
    void createsInstallment() {
      Result first = book.register(installment(1));

      assertThat(first.of(1)).isEqualTo(new New());
      LedgerRecord created = book.record(first.created(1));
      assertThat(created.isExpense()).isFalse();
      assertThat(created.startMonth()).hasToString("2027-01");
      assertThat(book.register(installment(1)).of(1)).isEqualTo(sameNumber(first.created(1)));
    }

    @Test
    @DisplayName("총액과 개월 수가 같고 첫 결제 월이 두 달 안인 할부가 하나면 연결한다")
    void linksInstallment() {
      book.installment("2027-01", 6, 600000, "개월이 다름");
      book.installment("2027-03", 3, 600000, "너무 늦음");
      book.installment("2026-11", 3, 600000, "승인 전");
      RecordKey matched = book.installment("2027-02", 3, 600000, "냉장고");

      assertThat(book.preview(installment(1)).of(1)).isEqualTo(linked(matched));
    }

    @Test
    @DisplayName("맞는 할부가 여럿이거나 여러 줄이 한 할부를 가리키면 묻는다")
    void ambiguous() {
      RecordKey first = book.installment("2027-01", 3, 600000, "냉장고");
      Result overlapped =
          book.preview(installment(1).approval("1111"), installment(2).approval("2222"));
      assertThat(overlapped.of(1)).isEqualTo(asked(AskReason.SEVERAL_TRANSACTIONS, first));
      assertThat(overlapped.of(2)).isEqualTo(asked(AskReason.SEVERAL_TRANSACTIONS, first));

      RecordKey second = book.installment("2027-01", 3, 600000, "세탁기");
      assertThat(book.preview(installment(1)).of(1))
          .isEqualTo(asked(AskReason.SEVERAL_RECORDS, first, second));
    }

    @Test
    @DisplayName("맞는 할부 없이 같은 금액의 지출이 있으면 할부를 지출로 적었는지 묻는다")
    void installmentAsExpense() {
      RecordKey expense = book.expense("2026-12-24", 600000, "냉장고");

      assertThat(book.preview(installment(1)).of(1))
          .isEqualTo(asked(AskReason.INSTALLMENT_AS_EXPENSE, expense));
    }

    @Test
    @DisplayName("금액이 다른 지출이나 정기 지출과는 대조하지 않는다")
    void skipsNameAndSchedule() {
      book.expense("2026-12-24", 200000, "예시가전");
      book.scheduled("예시가전", "2026-12-25", 600000, false);

      assertThat(book.preview(installment(1)).of(1)).isEqualTo(new New());
    }
  }

  private static Outcome sameNumber(RecordKey record) {
    return new Registered(MatchedBy.TRANSACTION_NUMBER, record, false);
  }

  private static Outcome linked(RecordKey record) {
    return new Registered(MatchedBy.LINKED, record, false);
  }

  private static Outcome otherReading(RecordKey record) {
    return new Registered(MatchedBy.OTHER_READING, record, true);
  }

  private static Outcome asked(AskReason reason, RecordKey... candidates) {
    return Asked.of(reason, List.of(candidates));
  }

  private static Outcome handled() {
    return Cancelled.of(CancellationStatus.ALREADY_HANDLED);
  }
}
