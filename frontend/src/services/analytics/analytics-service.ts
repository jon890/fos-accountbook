import {
  categoryBreakdownResponseSchema,
  monthlyTrendResponseSchema,
  type MonthlyTrendResponse,
} from "@/lib/schemas/responses/dashboard";
import { serverApiGet } from "@/lib/server/api/client";
import { ServerApiError } from "@/lib/server/api/types";
import type {
  AnalyticsPeriod,
  CategoryBreakdownWithDelta,
  CategoryWithDelta,
  MonthlyTrend,
  MonthlyTrendPoint,
} from "@/types/analytics";

const PERIOD_TO_MONTHS: Record<AnalyticsPeriod, number> = {
  m1: 1,
  m3: 3,
  m6: 6,
  y1: 12,
};

function monthKey(year: number, month: number): string {
  return `${year}-${String(month).padStart(2, "0")}`;
}

function isUnauthorized(error: unknown): boolean {
  return error instanceof ServerApiError && error.status === 401;
}

function computeTotalDelta(
  trend: MonthlyTrendResponse,
  current: { year: number; month: number },
  previous: { year: number; month: number },
): number | null {
  const amounts = new Map(
    trend.points.map((point) => [
      monthKey(point.year, point.month),
      point.totalExpense,
    ]),
  );

  return computeDelta(
    amounts.get(monthKey(current.year, current.month)) ?? 0,
    amounts.get(monthKey(previous.year, previous.month)) ?? 0,
  );
}

function getPreviousMonth(
  year: number,
  month: number,
): { year: number; month: number } {
  if (month === 1) {
    return { year: year - 1, month: 12 };
  }

  return { year, month: month - 1 };
}

function computeDelta(current: number, previous: number): number | null {
  if (previous <= 0) {
    return null;
  }

  return Math.round(((current - previous) / previous) * 100);
}

export async function getMonthlyTrend(
  familyUuid: string,
  period: AnalyticsPeriod,
  refYear: number,
  refMonth: number,
): Promise<MonthlyTrend> {
  const months = PERIOD_TO_MONTHS[period];
  const targets: Array<{ year: number; month: number }> = [];
  let cur = { year: refYear, month: refMonth };
  for (let i = 0; i < months; i += 1) {
    targets.unshift({ year: cur.year, month: cur.month });
    cur = getPreviousMonth(cur.year, cur.month);
  }

  const first = targets[0];
  const response = await serverApiGet(
    `/families/${familyUuid}/dashboard/stats/monthly-trend?from=${monthKey(first.year, first.month)}&to=${monthKey(refYear, refMonth)}`,
    { schema: monthlyTrendResponseSchema },
  );
  const amounts = new Map(
    response.points.map((point) => [
      monthKey(point.year, point.month),
      point.totalExpense,
    ]),
  );

  const points: MonthlyTrendPoint[] = targets.map((target) => ({
    ...target,
    totalExpense: amounts.get(monthKey(target.year, target.month)) ?? 0,
  }));

  const total = points.reduce((sum, p) => sum + p.totalExpense, 0);
  const average = points.length > 0 ? Math.round(total / points.length) : 0;

  return { period, points, average };
}

export async function getCategoryBreakdownWithDelta(
  familyUuid: string,
  year: number,
  month: number,
): Promise<CategoryBreakdownWithDelta> {
  const prev = getPreviousMonth(year, month);
  const [currentResult, trendResult] = await Promise.allSettled([
    serverApiGet(
      `/families/${familyUuid}/dashboard/stats/category-breakdown?year=${year}&month=${month}&compareWithPrev=true`,
      { schema: categoryBreakdownResponseSchema },
    ),
    serverApiGet(
      `/families/${familyUuid}/dashboard/stats/monthly-trend?from=${monthKey(prev.year, prev.month)}&to=${monthKey(year, month)}`,
      { schema: monthlyTrendResponseSchema },
    ),
  ]);

  // 인증 실패는 어느 요청에서 왔든 다른 실패보다 먼저 올려 로그인으로 보낸다 (docs/flow.md 「로그인 만료」)
  if (trendResult.status === "rejected" && isUnauthorized(trendResult.reason)) {
    throw trendResult.reason;
  }
  if (currentResult.status === "rejected") {
    throw currentResult.reason;
  }

  const current = currentResult.value;
  // 월별 합계만 실패하면 분포는 살리고 전체 합계의 전월 대비만 비운다
  const totalDelta =
    trendResult.status === "fulfilled"
      ? computeTotalDelta(trendResult.value, { year, month }, prev)
      : null;

  const items: CategoryWithDelta[] = current.items.map((item) => {
    return {
      categoryUuid: item.categoryUuid,
      name: item.name ?? "Unknown",
      icon: item.icon ?? "💰",
      color: item.color,
      totalAmount: item.totalAmount,
      percentage: Math.round(item.percentage),
      deltaPercent:
        item.deltaPercent == null ? null : Math.round(item.deltaPercent),
      isNew: item.previousAmount === 0 && item.totalAmount > 0,
    };
  });

  return {
    year: current.year,
    month: current.month,
    totalExpense: current.totalExpense,
    totalDelta,
    items,
  };
}
