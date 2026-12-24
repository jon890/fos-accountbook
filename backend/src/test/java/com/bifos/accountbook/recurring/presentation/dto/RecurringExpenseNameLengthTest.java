package com.bifos.accountbook.recurring.presentation.dto;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.math.BigDecimal;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** MySQL 의 VARCHAR(100) 은 이모지도 한 글자로 센다. H2 는 두 글자로 세어 저장까지 확인할 수 없으므로 검증만 본다. */
@DisplayName("반복 지출 이름 길이 검증")
class RecurringExpenseNameLengthTest {

  private static ValidatorFactory factory;
  private static Validator validator;

  @BeforeAll
  static void setUp() {
    factory = Validation.buildDefaultValidatorFactory();
    validator = factory.getValidator();
  }

  @AfterAll
  static void tearDown() {
    factory.close();
  }

  @Test
  @DisplayName("이모지 100개 이름은 받고 101개는 거절한다")
  void countsEmojiAsOneCharacter() {
    assertThat(validator.validate(create("😀".repeat(100)))).isEmpty();
    assertThat(validator.validate(update("😀".repeat(100)))).isEmpty();

    assertThat(validator.validate(create("😀".repeat(101))))
        .extracting(ConstraintViolation::getMessage)
        .containsExactly("이름은 100자 이하여야 합니다");
    assertThat(validator.validate(update("😀".repeat(101))))
        .extracting(ConstraintViolation::getMessage)
        .containsExactly("이름은 100자 이하여야 합니다");
  }

  private CreateRecurringExpenseRequest create(String name) {
    return new CreateRecurringExpenseRequest("category", name, BigDecimal.ONE, 1, null, null, null);
  }

  private UpdateRecurringExpenseRequest update(String name) {
    return new UpdateRecurringExpenseRequest(null, name, null, null, null, null, null);
  }
}
