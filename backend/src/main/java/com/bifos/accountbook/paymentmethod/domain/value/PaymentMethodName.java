package com.bifos.accountbook.paymentmethod.domain.value;

import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 결제수단 이름. 앞뒤 공백을 떼고 연속 공백을 하나로 줄인 값이다.
 *
 * <p>같은 이름인지는 DB 의 문자 정렬이 아니라 {@link #isSameAs} 로 판단한다. 정렬은 악센트만 다른 글자도 같게 본다.
 */
public record PaymentMethodName(String value) {

  public static final int MAX_LENGTH = 50;

  /** 줄 바꿈과 탭, 전각 공백처럼 화면에서 빈칸으로 보이는 글자. */
  private static final Pattern BLANKS = Pattern.compile("[\\s\\p{Z}]+");

  /**
   * @throws BusinessException 공백을 정리한 이름이 비었거나 50자를 넘으면 INVALID_INPUT_VALUE
   */
  public static PaymentMethodName from(String raw) {
    String value = BLANKS.matcher(raw).replaceAll(" ").strip();
    if (value.isEmpty() || value.length() > MAX_LENGTH) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "결제수단 이름은 공백을 뺀 1~50자여야 합니다");
    }
    return new PaymentMethodName(value);
  }

  /** 대소문자만 다르면 같은 이름이다. */
  public boolean isSameAs(String storedName) {
    return value.toLowerCase(Locale.ROOT).equals(storedName.toLowerCase(Locale.ROOT));
  }
}
