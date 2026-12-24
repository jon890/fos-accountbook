package com.bifos.accountbook.paymentmethod.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.paymentmethod.application.dto.PaymentMethodRequest;
import com.bifos.accountbook.paymentmethod.application.dto.PlannedPaymentMethod;
import com.bifos.accountbook.shared.TestFixturesSupport;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@DisplayName("결제수단을 저장하지 않고 미리 본 결과")
class PaymentMethodPlanTest extends TestFixturesSupport {

  @Autowired private PaymentMethodService paymentMethodService;

  @Test
  @DisplayName("있는 이름, 지운 이름, 처음 보는 이름, 되풀이한 이름 모두 실제로 추가한 결과와 같고 저장하지 않는다")
  void sameAsAdding() {
    CustomUuid user = fixtures.getDefaultUser().getUuid();
    Family family = fixtures.getDefaultFamily();
    paymentMethodService.addPaymentMethod(
        user, family.getUuid(), new PaymentMethodRequest("생활비 Card"));
    String deleted =
        paymentMethodService
            .addPaymentMethod(user, family.getUuid(), new PaymentMethodRequest("Old 카드"))
            .getUuid();
    paymentMethodService.deletePaymentMethod(user, family.getUuid(), CustomUuid.from(deleted));
    List<String> names = List.of("생활비 card", "old  카드", "새 Card", " 새 CARD ", "현금");

    Map<String, PlannedPaymentMethod> planned =
        paymentMethodService.planPaymentMethods(family.getUuid(), names);

    assertThat(paymentMethodService.planPaymentMethods(family.getUuid(), names)).isEqualTo(planned);
    Map<String, PlannedPaymentMethod> added = new LinkedHashMap<>();
    for (String name : names) {
      var response =
          paymentMethodService.addPaymentMethod(
              user, family.getUuid(), new PaymentMethodRequest(name));
      added.put(name, new PlannedPaymentMethod(response.getName(), response.isCreated()));
    }
    assertThat(planned).isEqualTo(added);
  }
}
