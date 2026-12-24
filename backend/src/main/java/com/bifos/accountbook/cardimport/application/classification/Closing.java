package com.bifos.accountbook.cardimport.application.classification;

/**
 * 저장할 취소의 끝냄.
 *
 * @param record 사용자가 고른 원래 기록. 모르거나 아니라고 했으면 null
 * @param closedId 고칠 저장된 행. 새 행을 더하면 null
 * @param renumbers 고칠 행의 거래 번호를 바꾸고 빈 값을 채운다
 */
public record Closing(CardLine line, RecordKey record, Long closedId, boolean renumbers) {}
