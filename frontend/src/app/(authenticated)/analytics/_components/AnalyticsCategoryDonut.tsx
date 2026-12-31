"use client";

import dynamic from "next/dynamic";
import { getCategoryChartColors } from "@/lib/utils/category-chart-color";
import { formatCurrency } from "@/lib/utils/format";
import type { CategoryBreakdownWithDelta } from "@/types/analytics";

interface AnalyticsCategoryDonutProps {
  breakdown: CategoryBreakdownWithDelta;
  topN?: number;
}

const AnalyticsCategoryDonutChart = dynamic(
  () => import("./AnalyticsCategoryDonutChart"),
  {
    ssr: false,
    loading: () => (
      <div className="size-[184px]">
        <div className="ab-skel [--skel-h:100%]" />
      </div>
    ),
  },
);

const MONTH_LABEL = [
  "1월", "2월", "3월", "4월", "5월", "6월",
  "7월", "8월", "9월", "10월", "11월", "12월",
];

function DeltaBadge({ delta }: { delta: number }) {
  let color = "text-fg-muted";
  let arrow = "·";
  if (delta > 0) {
    color = "text-workspace-danger";
    arrow = "↑";
  } else if (delta < 0) {
    color = "text-workspace-positive";
    arrow = "↓";
  }

  return (
    <span className={`text-[11px] font-semibold ${color}`}>
      {arrow} {Math.abs(delta)}%
    </span>
  );
}

export function AnalyticsCategoryDonut({
  breakdown,
  topN = 6,
}: AnalyticsCategoryDonutProps) {
  const { totalExpense, totalDelta, items, month } = breakdown;
  const isEmpty = items.length === 0;
  const topItems = items.slice(0, topN);
  const colors = getCategoryChartColors(items);

  return (
    <div className="workspace-panel workspace-padding">
      <h2 className="workspace-section-title">카테고리 분포</h2>
      <p className="mb-4 mt-1 text-xs text-workspace-muted">이번 달 지출 비중</p>
      {isEmpty ? (
        <p className="text-sm text-fg-muted text-center py-8">이번 달 지출 없음</p>
      ) : (
        <div className="flex flex-col gap-4 items-center 2xl:flex-row 2xl:items-center">
          <div className="relative shrink-0 size-[184px]">
            <AnalyticsCategoryDonutChart breakdown={breakdown} />

            <div className="absolute inset-0 flex flex-col items-center justify-center pointer-events-none gap-0.5">
              <span className="text-[11px] text-fg-muted">{MONTH_LABEL[month - 1]} 지출</span>
              <span className="workspace-amount max-w-[122px] text-center text-lg leading-tight text-workspace-ink">
                {formatCurrency(totalExpense)}
              </span>
              {totalDelta !== null && <DeltaBadge delta={totalDelta} />}
            </div>
          </div>

          <div className="grid w-full min-w-0 flex-1 grid-cols-2 gap-3 2xl:flex 2xl:flex-col">
            {topItems.map((item) => {
              return (
                <div key={item.categoryUuid} className="flex items-center gap-2">
                  <span
                    className="size-2 rounded-full shrink-0"
                    style={{ background: colors.get(item.categoryUuid) }}
                    aria-hidden="true"
                  />
                  <span className="text-xs font-medium text-fg truncate flex-1">{item.name}</span>
                  <span className="num text-xs text-fg-muted shrink-0">{item.percentage}%</span>
                </div>
              );
            })}
          </div>
        </div>
      )}
    </div>
  );
}
