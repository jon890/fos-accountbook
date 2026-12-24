package com.bifos.accountbook.cardimport.application.classification;

import java.util.List;

/**
 * 분류 결과.
 *
 * @param lines rowIndex 순
 * @param closings 등록할 때 저장할 취소의 끝냄
 */
public record Classification(List<ClassifiedLine> lines, List<Closing> closings) {

  public record ClassifiedLine(CardLine line, Outcome outcome) {}
}
