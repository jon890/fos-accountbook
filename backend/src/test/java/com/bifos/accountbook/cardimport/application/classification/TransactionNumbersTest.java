package com.bifos.accountbook.cardimport.application.classification;

import static com.bifos.accountbook.cardimport.application.classification.CardBook.cancellation;
import static com.bifos.accountbook.cardimport.application.classification.CardBook.cardBill;
import static com.bifos.accountbook.cardimport.application.classification.CardBook.purchase;
import static org.assertj.core.api.Assertions.assertThat;

import com.bifos.accountbook.cardimport.domain.value.MerchantName;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("카드 거래 번호")
class TransactionNumbersTest {

  private static final String CAFE = MerchantName.hash("예시카페");

  @Test
  @DisplayName("승인번호가 있는 구매는 카드사, 승인번호, 승인일, 카드로 만든다")
  void purchaseWithApproval() {
    assertThat(numbers(purchase(1).approval("12345678").card("1234").at("13:12")))
        .containsExactly("A:lotte:12345678:2026-12-24:1234");
    assertThat(numbers(purchase(1).approval("AB12"))).containsExactly("A:lotte:AB12:2026-12-24:-");
  }

  @Test
  @DisplayName("승인번호가 없는 구매는 시각과 금액, 가맹점으로 만들고 없는 값은 - 로 쓴다")
  void purchaseWithoutApproval() {
    assertThat(numbers(purchase(1).card("1234").at("13:12")))
        .containsExactly("N:lotte:2026-12-24:1312:KRW4500:1234:" + CAFE + ":1");
    assertThat(numbers(purchase(1)))
        .containsExactly("N:lotte:2026-12-24:-:KRW4500:-:" + CAFE + ":1");
  }

  @Test
  @DisplayName("취소는 구매와 승인번호가 같아도 번호가 겹치지 않는다")
  void cancellationNumber() {
    assertThat(
            numbers(
                purchase(1).approval("12345678").card("1234"),
                cancellation(2).approval("12345678").card("1234").at("10:05")))
        .containsExactly(
            "A:lotte:12345678:2026-12-24:1234",
            "C:lotte:12345678:2026-12-24:1005:KRW4500:1234:" + CAFE + ":1");
    assertThat(numbers(cancellation(1)))
        .containsExactly("C:lotte:-:2026-12-24:-:KRW4500:-:" + CAFE + ":1");
  }

  @Test
  @DisplayName("해외 결제는 원화 대신 통화와 끝의 0 을 뺀 현지 금액을 쓴다")
  void foreignAmount() {
    assertThat(numbers(purchase(1).won(17000).foreign("USD", "12.340")))
        .containsExactly("N:lotte:2026-12-24:-:USD12.34:-:" + CAFE + ":1");
    assertThat(numbers(purchase(1).won(18000).foreign("JPY", "1500.000")))
        .containsExactly("N:lotte:2026-12-24:-:JPY1500:-:" + CAFE + ":1");
  }

  @Test
  @DisplayName("순번은 같은 종류에서 나머지 값이 모두 같은 줄을 줄 번호 순으로 센다")
  void ordinals() {
    List<CardLine> lines =
        assign(
            purchase(7),
            cancellation(3),
            purchase(2),
            purchase(5).won(5000),
            cardBill(6),
            purchase(9).merchant("(주) 예시 카페"));

    assertThat(lines).extracting(CardLine::rowIndex).containsExactly(2, 3, 5, 6, 7, 9);
    assertThat(lines).extracting(CardLine::ordinal).containsExactly(1, 1, 1, 1, 2, 3);
    assertThat(lines.get(3).number()).isNull();
  }

  @Test
  @DisplayName("가장 긴 값으로 만든 번호도 저장할 칸의 100자를 넘지 않는다")
  void fitsColumn() {
    String longest =
        numbers(
                cancellation(1)
                    .company("kakaobank")
                    .approval("ABCDEF123456")
                    .at("23:59")
                    .foreign("USD", "9999999999.999")
                    .card("1234"))
            .getFirst();
    assertThat(longest.length() + 2).isLessThanOrEqualTo(100);
  }

  private static List<CardLine> assign(CardBook.Line... lines) {
    return TransactionNumbers.assign(Arrays.stream(lines).map(CardBook.Line::toCardLine).toList());
  }

  private static List<String> numbers(CardBook.Line... lines) {
    return assign(lines).stream().map(CardLine::number).toList();
  }
}
