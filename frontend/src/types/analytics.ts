/**
 * Analytics 관련 타입
 */

export const ANALYTICS_PERIODS = ["m1", "m3", "m6", "y1"] as const;
export type AnalyticsPeriod = (typeof ANALYTICS_PERIODS)[number];

export interface MonthlyTrendPoint {
  year: number;
  month: number; // 1~12
  totalExpense: number;
}

export interface MonthlyTrend {
  period: AnalyticsPeriod;
  points: MonthlyTrendPoint[]; // 시간 asc 정렬
  average: number; // 기간 평균
}

export interface CategoryWithDelta {
  categoryUuid: string;
  name: string;
  icon: string;
  color: string | null; // 카테고리 화면에서 고른 저장 색. 없으면 null
  totalAmount: number;
  percentage: number;
  deltaPercent: number | null; // 전월 대비 %, null = 비교 불가(직전 달 0원 포함)
  isNew: boolean; // 직전 달 0원에서 이번 달 새로 생긴 지출
}

// `getCategoryBreakdownWithDelta` 의 반환 형태
export interface CategoryBreakdownWithDelta {
  year: number;
  month: number;
  totalExpense: number;
  totalDelta: number | null; // 전체 합계의 전월 대비 %, null = 직전 달 지출이 0원이거나 월별 합계 조회 실패
  items: CategoryWithDelta[];
}
