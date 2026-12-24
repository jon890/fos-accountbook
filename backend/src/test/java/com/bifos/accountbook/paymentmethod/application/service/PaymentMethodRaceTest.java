package com.bifos.accountbook.paymentmethod.application.service;

import com.bifos.accountbook.shared.FosSpringBootTest;
import org.junit.jupiter.api.DisplayName;

@FosSpringBootTest
@DisplayName("결제수단의 동시 추가와 삭제")
class PaymentMethodRaceTest extends PaymentMethodRaceScenarios {}
