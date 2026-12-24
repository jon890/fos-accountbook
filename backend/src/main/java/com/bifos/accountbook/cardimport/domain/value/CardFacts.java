package com.bifos.accountbook.cardimport.domain.value;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 화면에서 읽은 카드 거래 하나의 값. 새로 읽은 줄과 저장된 거래를 같은 규칙으로 비교한다.
 *
 * @param approvalNumber 화면에 없으면 null
 * @param cardRef 카드 번호 끝 네 자리. 가려진 자리는 {@code *}, 화면에 없으면 null
 * @param time 화면에 없으면 null
 * @param amount 원화 금액. 화면에 없으면 null
 * @param foreignAmount 국내 결제는 null
 */
public record CardFacts(
    String cardCompany,
    String approvalNumber,
    String cardRef,
    LocalDate date,
    LocalTime time,
    BigDecimal amount,
    ForeignAmount foreignAmount,
    String merchant) {

  private static final char MASKED = '*';

  public boolean sameCompany(CardFacts other) {
    return cardCompany.equals(other.cardCompany);
  }

  public boolean bothApproved(CardFacts other) {
    return approvalNumber != null && other.approvalNumber != null;
  }

  /** 승인번호를 둘 다 알고 카드사와 승인번호가 같다. */
  public boolean sameApproval(CardFacts other) {
    return bothApproved(other) && sameCompany(other) && approvalNumber.equals(other.approvalNumber);
  }

  /** 승인번호를 둘 다 알고 서로 다르다. */
  public boolean differentApproval(CardFacts other) {
    return bothApproved(other) && !sameApproval(other);
  }

  /** 둘 다 해외 결제면 통화와 현지 금액으로, 아니면 원화로 비교한다. 원화 환산액은 나중에 달라질 수 있다. */
  public boolean sameAmount(CardFacts other) {
    if (foreignAmount != null && other.foreignAmount != null) {
      return foreignAmount.equals(other.foreignAmount);
    }
    return amount.compareTo(other.amount) == 0;
  }

  public boolean onlyOneIsForeign(CardFacts other) {
    return (foreignAmount == null) != (other.foreignAmount == null);
  }

  /** 한쪽이 없거나 네 자리를 하나씩 비교해 같으면 맞는다. 가려진 자리는 아무 숫자와 같다. */
  public boolean cardMatches(CardFacts other) {
    if (cardRef == null || other.cardRef == null) {
      return true;
    }
    for (int i = 0; i < cardRef.length(); i++) {
      char mine = cardRef.charAt(i);
      char theirs = other.cardRef.charAt(i);
      if (mine != theirs && mine != MASKED && theirs != MASKED) {
        return false;
      }
    }
    return true;
  }

  /** 화면에 보이는 카드 숫자의 수. */
  public int visibleCardDigits() {
    return cardRef == null ? 0 : (int) cardRef.chars().filter(c -> c != MASKED).count();
  }

  public boolean bothTimed(CardFacts other) {
    return time != null && other.time != null;
  }

  public boolean sameTime(CardFacts other) {
    return bothTimed(other) && time.equals(other.time);
  }

  /** 시각을 둘 다 알고 서로 다르다. */
  public boolean differentTime(CardFacts other) {
    return bothTimed(other) && !time.equals(other.time);
  }

  public boolean similarMerchant(CardFacts other) {
    return MerchantName.isSimilar(merchant, other.merchant);
  }

  /** 모르는 승인번호, 카드, 시각을 같은 거래의 다른 기록에서 채운다. */
  public CardFacts filledFrom(CardFacts other) {
    return new CardFacts(
        cardCompany,
        approvalNumber != null ? approvalNumber : other.approvalNumber,
        cardRef != null ? cardRef : other.cardRef,
        date,
        time != null ? time : other.time,
        amount,
        foreignAmount != null ? foreignAmount : other.foreignAmount,
        merchant);
  }
}
