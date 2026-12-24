/**
 * 목록, 합계, 필터, 정렬에 쓸 금액을 고른다.
 * 지출은 백엔드가 준 실부담액이고, 실부담액이 없는 수입은 금액 그대로다.
 */
export function getNetAmount(item: { amount: number; netAmount?: number }): number {
  return item.netAmount ?? item.amount;
}
