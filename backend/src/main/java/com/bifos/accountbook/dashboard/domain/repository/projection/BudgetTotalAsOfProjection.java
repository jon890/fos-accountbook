package com.bifos.accountbook.dashboard.domain.repository.projection;

import java.math.BigDecimal;

/**
 * 시각 당시 예산 대상 지출 합계 (ADR-B31).
 *
 * @param total 당시 상태로 되짚은 예산 대상 지출의 합
 * @param untracked 기준 시각 뒤에 수정 시각이 올랐는데 고치기 전 값이 없는 지출 수. 0 보다 크면 합계를 믿을 수 없다
 */
public record BudgetTotalAsOfProjection(BigDecimal total, long untracked) {}
