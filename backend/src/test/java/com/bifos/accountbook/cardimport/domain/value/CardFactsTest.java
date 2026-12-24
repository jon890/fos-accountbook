package com.bifos.accountbook.cardimport.domain.value;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("카드 거래 값의 비교")
class CardFactsTest {

  @ParameterizedTest(name = "{0} → {1}")
  @CsvSource({
    "(주)예시카페, 예시카페",
    "㈜ 예시-카페, 예시카페",
    "주식회사 예시카페 1호점, 예시카페1호점",
    "ＥＸＡＭＰＬＥ Cafe, examplecafe",
    "***, ''"
  })
  @DisplayName("가맹점 이름은 전각, 대소문자, 회사 표기, 기호를 정리한다")
  void normalizesMerchant(String raw, String expected) {
    assertThat(MerchantName.normalize(raw)).isEqualTo(expected);
  }

  @ParameterizedTest(name = "{0} / {1} → {2}")
  @CsvSource({
    "예시카페, 예시카페 강남점, true",
    "예시, 예시카페, true",
    "예, 예시카페, false",
    "예, 예, true",
    "예시카페, 예시마트, false",
    "***, 예시카페, false"
  })
  @DisplayName("정리한 이름이 같거나 두 글자 이상에서 한쪽이 다른 쪽을 포함하면 비슷하다")
  void similarMerchant(String left, String right, boolean expected) {
    assertThat(MerchantName.isSimilar(left, right)).isEqualTo(expected);
    assertThat(MerchantName.isSimilar(right, left)).isEqualTo(expected);
  }

  @ParameterizedTest(name = "{0} / {1} → {2}")
  @CsvSource(
      value = {
        "1234, 1234, true",
        "**34, 1234, true",
        "1**4, *23*, true",
        "1234, 1235, false",
        "**35, 1234, false",
        "null, 1234, true"
      },
      nullValues = "null")
  @DisplayName("카드는 가려진 자리와 없는 값을 아무 숫자와 같게 본다")
  void cardMatches(String left, String right, boolean expected) {
    assertThat(card(left).cardMatches(card(right))).isEqualTo(expected);
    assertThat(card(right).cardMatches(card(left))).isEqualTo(expected);
  }

  @Test
  @DisplayName("둘 다 해외 결제면 원화가 달라도 현지 금액으로 비교한다")
  void foreignAmount() {
    CardFacts before = foreign("17000", "12.34");
    CardFacts after = foreign("17300", "12.340");
    CardFacts domestic = foreign("17000", null);

    assertThat(before.sameAmount(after)).isTrue();
    assertThat(before.sameAmount(domestic)).isTrue();
    assertThat(after.sameAmount(domestic)).isFalse();
    assertThat(after.onlyOneIsForeign(domestic)).isTrue();
  }

  private static CardFacts card(String cardRef) {
    return new CardFacts(
        "lotte", null, cardRef, LocalDate.of(2026, 12, 24), null, BigDecimal.TEN, null, "예시");
  }

  private static CardFacts foreign(String won, String usd) {
    return new CardFacts(
        "lotte",
        null,
        null,
        LocalDate.of(2026, 12, 24),
        null,
        new BigDecimal(won),
        usd == null ? null : new ForeignAmount("USD", new BigDecimal(usd)),
        "예시");
  }
}
