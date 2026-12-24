package com.bifos.accountbook.shared.exception;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.shared.AbstractControllerTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;

@DisplayName("읽을 수 없는 요청 본문")
class UnreadableRequestBodyTest extends AbstractControllerTest {

  private String familyPath;

  @BeforeEach
  void setUp() {
    fixtures.getDefaultUser();
    Family family = fixtures.getDefaultFamily();
    familyPath = "/api/v1/families/" + family.getUuid().getValue();
  }

  @ParameterizedTest(name = "{0} 의 {1}")
  @CsvSource(
      delimiter = '|',
      quoteCharacter = '`',
      value = {
        "/recurring-expenses | amount | {\"amount\":\"만원\"}",
        "/recurring-expenses | dayOfMonth | {\"dayOfMonth\":99999999999}",
        "/recurring-incomes | schedule.kind | {\"schedule\":{\"kind\":\"WEEKLY\"}}",
        "/installments | installmentMonths | {\"installmentMonths\":\"열두 달\"}",
        "/budget-items | categoryUuids | {\"categoryUuids\":\"식비\"}",
      })
  @DisplayName("필드의 형식이 맞지 않으면 400 과 필드 이름을 돌려준다")
  void rejectsMistypedField(String path, String field, String body) throws Exception {
    mockMvc
        .perform(post(familyPath + path).contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.success").value(false))
        .andExpect(jsonPath("$.message").value("'" + field + "' 필드의 형식이 올바르지 않습니다"))
        .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST_BODY"))
        .andExpect(jsonPath("$.error.field").value(field));
  }

  @Test
  @DisplayName("목록 안의 필드는 몇 번째 원소인지 함께 돌려준다")
  void rejectsMistypedFieldInList() throws Exception {
    mockMvc
        .perform(
            put(familyPath + "/monthly-goals/2026-12")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedVersion\":0,\"items\":[{\"amount\":1},{\"amount\":\"만원\"}]}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.field").value("items[1].amount"));
  }

  @ParameterizedTest(name = "[{0}]")
  @ValueSource(strings = {"", "{\"name\":", "이름"})
  @DisplayName("본문이 없거나 JSON 이 아니면 400 과 이유를 돌려준다")
  void rejectsMissingOrBrokenJson(String body) throws Exception {
    mockMvc
        .perform(
            post(familyPath + "/recurring-expenses")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("요청 본문이 없거나 JSON 형식이 올바르지 않습니다"))
        .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST_BODY"));
  }
}
