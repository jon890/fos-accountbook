package com.bifos.accountbook.cardimport.application.service;

import com.bifos.accountbook.shared.FosSpringBootTest;
import org.junit.jupiter.api.DisplayName;

@FosSpringBootTest
@DisplayName("카드 거래의 동시 등록")
class CardTransactionRaceTest extends CardTransactionRaceScenarios {}
