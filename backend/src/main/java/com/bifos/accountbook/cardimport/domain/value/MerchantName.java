package com.bifos.accountbook.cardimport.domain.value;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.HexFormat;
import java.util.Locale;

/** 화면마다 표기가 다른 가맹점 이름을 정리해 비교한다. */
public final class MerchantName {

  private static final int HASH_LENGTH = 12;
  private static final int MIN_PARTIAL_LENGTH = 2;

  private MerchantName() {}

  /** NFKC, 소문자, 회사 표기 빼기, 글자와 숫자만 남기기 순서로 정리한다. 남는 글자가 없으면 빈 문자열이다. */
  public static String normalize(String raw) {
    if (raw == null) {
      return "";
    }
    String name =
        Normalizer.normalize(raw, Normalizer.Form.NFKC)
            .toLowerCase(Locale.ROOT)
            .replace("(주)", "")
            .replace("주식회사", "");
    return name.codePoints()
        .filter(Character::isLetterOrDigit)
        .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
        .toString();
  }

  /** 정리한 두 이름이 같거나, 둘 다 두 글자 이상이고 한쪽이 다른 쪽을 포함한다. */
  public static boolean isSimilar(String left, String right) {
    String a = normalize(left);
    String b = normalize(right);
    if (a.equals(b)) {
      return true;
    }
    return a.length() >= MIN_PARTIAL_LENGTH
        && b.length() >= MIN_PARTIAL_LENGTH
        && (a.contains(b) || b.contains(a));
  }

  /** 거래 번호에 넣는, 정리한 이름의 SHA-256 앞 12자리. */
  public static String hash(String raw) {
    try {
      byte[] digest =
          MessageDigest.getInstance("SHA-256")
              .digest(normalize(raw).getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(digest).substring(0, HASH_LENGTH);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 을 쓸 수 없다", e);
    }
  }
}
