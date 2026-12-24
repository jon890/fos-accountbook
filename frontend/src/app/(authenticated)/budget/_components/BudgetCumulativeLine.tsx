"use client";

import dynamic from "next/dynamic";
import { formatCurrency } from "@/lib/utils/format";
import type { ChartEntry } from "./BudgetCumulativeLineChart";

interface BudgetCumulativeLineProps {
  /** null 은 조회 실패 */
  dailyExpenses: { date: string; income: number; expense: number }[] | null;
  /** null 은 예산을 모름. 예산 선과 비율을 숨긴다 */
  budget: number | null;
  daysInMonth: number;
}

const BudgetCumulativeLineChart = dynamic(
  () => import("./BudgetCumulativeLineChart"),
  {
    ssr: false,
    loading: () => (
      <div className="h-48 md:h-64">
        <div className="ab-skel [--skel-h:100%]" />
      </div>
    ),
  },
);

export function BudgetCumulativeLine({
  dailyExpenses,
  budget,
  daysInMonth,
}: BudgetCumulativeLineProps) {
  if (dailyExpenses === null) {
    return (
      <div className="bg-bg-elev border border-border rounded-2xl p-5 md:p-6">
        <p className="text-sm font-semibold text-fg">이번 달 누적 지출</p>
        <p className="py-6 text-center text-sm text-fg-muted">
          누적 지출을 불러오지 못했어요
        </p>
      </div>
    );
  }

  // 일자별 expense 맵 (missing 날은 0 보간)
  const expenseByDay = new Map<number, number>();
  for (const item of dailyExpenses) {
    const day = new Date(item.date).getDate();
    expenseByDay.set(day, item.expense);
  }

  const chartData: ChartEntry[] = [];
  let cumulative = 0;
  for (let day = 1; day <= daysInMonth; day++) {
    const daily = expenseByDay.get(day) ?? 0;
    cumulative += daily;
    chartData.push({
      day,
      cumulative,
      dailyExpense: daily,
      exceeded: budget !== null && cumulative >= budget,
    });
  }

  const lastEntry = chartData[chartData.length - 1];
  const totalCumulative = lastEntry?.cumulative ?? 0;
  let pct = 0;
  if (budget !== null && budget > 0) {
    pct = Math.min(Math.round((totalCumulative / budget) * 100), 100);
  }

  return (
    <div className="bg-bg-elev border border-border rounded-2xl p-5 md:p-6">
      {/* 헤더 */}
      <div className="flex items-center justify-between mb-4">
        <p className="text-sm font-semibold text-fg">이번 달 누적 지출</p>
        <div className="flex items-center gap-3 text-xs text-fg-muted">
          <span className="flex items-center gap-1">
            <span
              className="inline-block w-3 h-0.5 rounded"
              style={{ backgroundColor: "var(--color-brand-500)" }}
            />
            누적
          </span>
          {budget !== null && (
            <span className="flex items-center gap-1">
              <span
                className="inline-block w-3 border-t border-dashed"
                style={{ borderColor: "var(--color-brand-700)" }}
              />
              예산
            </span>
          )}
        </div>
      </div>

      {/* 차트 */}
      <div className="h-48 md:h-64">
        <BudgetCumulativeLineChart chartData={chartData} budget={budget} />
      </div>

      {/* 하단 요약 */}
      <p className="mt-3 text-xs text-fg-muted text-right">
        오늘까지{" "}
        <span className="num font-semibold text-fg">
          {formatCurrency(totalCumulative)}
        </span>
        {budget !== null && ` (${pct}%)`}
      </p>
    </div>
  );
}
