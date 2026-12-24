package com.bifos.accountbook.cardimport.application.service;

/**
 * 새 거래로 저장한(미리보기에서는 저장할) 기록.
 *
 * @param uuid 미리보기에서는 null
 * @param categoryName 할부는 null
 * @param paymentMethodName 고르지 않았거나 할부면 null
 */
record RecordedTransaction(
    String uuid, String categoryName, boolean categoryDefaulted, String paymentMethodName) {}
