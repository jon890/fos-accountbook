package com.bifos.accountbook.paymentmethod.application.dto;

/**
 * 저장하기 전에 본, 결제수단을 추가한 결과.
 *
 * @param name 지출에 보일 이름
 * @param created 새로 만들면 참. 있던 것을 쓰거나 지운 것을 되살리면 거짓이다
 */
public record PlannedPaymentMethod(String name, boolean created) {}
