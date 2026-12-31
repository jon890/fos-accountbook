"use client";

import { Button } from "@/components/ui/button";
import { Progress } from "@/components/ui/progress";
import { cn } from "@/lib/client/utils";
import { formatCurrency } from "@/lib/utils/format";
import type { CategoryBreakdownItem, DashboardStats } from "@/types/dashboard";
import { AlertTriangle, Settings, ArrowUpRight } from "lucide-react";
import { useAppRouter } from "@/lib/client/navigation";
import type { BudgetItem } from "@/types/budget-item";
import type { CategoryResponse } from "@/types/category";
import { BudgetCategoryBars } from "./BudgetCategoryBars";
import { BudgetItemsSection } from "./BudgetItemsSection";
import { BudgetCumulativeLine } from "./BudgetCumulativeLine";

interface BudgetClientProps {
  /** null 은 조회 실패. 예산 0(미설정)과 구분한다 */
  stats: Pick<DashboardStats, "budget" | "monthlyExpense" | "remainingBudget"> | null;
  year: number;
  month: number;
  day: number;
  /** null 은 조회 실패 */
  dailyExpenses: { date: string; income: number; expense: number }[] | null;
  /** null 은 조회 실패 */
  categoryItems: CategoryBreakdownItem[] | null;
  budgetItems: BudgetItem[];
  expenseCategories: CategoryResponse[];
  budgetItemsFailed: boolean;
}

export function BudgetClient({
  stats,
  year,
  month,
  day,
  dailyExpenses,
  categoryItems,
  budgetItems,
  expenseCategories,
  budgetItemsFailed,
}: BudgetClientProps) {
  const router = useAppRouter();

  const { budget, monthlyExpense, remainingBudget } = stats ?? {
    budget: 0,
    monthlyExpense: 0,
    remainingBudget: 0,
  };
  const isBudgetExceeded = remainingBudget < 0;
  const hasBudget = budget > 0;

  const usagePercent = hasBudget
    ? Math.min(Math.round((monthlyExpense / budget) * 100), 100)
    : 0;

  const remainingPercent = hasBudget
    ? Math.max(Math.round((remainingBudget / budget) * 100), 0)
    : 0;

  const daysInMonth = new Date(year, month, 0).getDate();
  const dayOfMonth = day;
  const daysRemaining = Math.max(daysInMonth - dayOfMonth, 0);

  const dailyAverage =
    dayOfMonth > 0 ? Math.round(monthlyExpense / dayOfMonth) : 0;
  const recommendedDailyBudget =
    daysRemaining > 0
      ? Math.max(Math.round(remainingBudget / daysRemaining), 0)
      : 0;

  return (
    <div data-workspace-view="budget" className="space-y-6 md:space-y-8">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <p className="workspace-kicker mb-1">이번 달 · <span>{year}년 {month}월</span></p>
          <h1 className="workspace-page-title">예산 관리</h1>
          <p className="mt-1 text-sm text-workspace-muted">예산 사용 현황과 남은 생활비</p>
        </div>
      </div>

      {!stats && (
        <section className="workspace-panel workspace-padding text-center text-sm text-workspace-muted">예산과 이번 달 지출을 불러오지 못했어요</section>
      )}

      {stats && !hasBudget && (
        <section className="workspace-panel workspace-padding flex flex-col items-start gap-3">
          <h2 className="workspace-section-title">예산이 설정되지 않았습니다</h2>
          <p className="text-sm text-workspace-muted">월별 예산을 설정하면 지출을 효과적으로 관리할 수 있어요</p>
          <Button className="workspace-button" onClick={() => router.push("/settings")}><Settings className="size-4" />예산 설정하기</Button>
        </section>
      )}

      {hasBudget && (
        <section aria-label="이번 달 예산" className="workspace-panel overflow-hidden">
          <div className="grid lg:grid-cols-[minmax(0,1.45fr)_minmax(240px,1fr)]">
            <div className="workspace-padding">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <p className="workspace-kicker">{isBudgetExceeded ? "예산 초과" : "예산 남은 금액"}</p>
                {isBudgetExceeded ? <span className="workspace-badge bg-workspace-danger-soft text-workspace-danger"><AlertTriangle className="size-3" />초과</span> :
                  <span className="workspace-badge bg-workspace-accent-soft text-workspace-accent">{daysRemaining}일 남음</span>}
              </div>
              <p className={cn("workspace-display mt-2 mb-1", isBudgetExceeded && "text-workspace-danger")}>
                {isBudgetExceeded ? "-" : ""}{formatCurrency(Math.abs(remainingBudget))}
              </p>
              <p className="num text-sm text-workspace-muted">총 예산 {formatCurrency(budget)}</p>
              <div className="mt-5 mb-3 flex items-baseline justify-between text-sm">
                <span className="text-workspace-muted">사용률</span>
                <span className={cn("workspace-amount", isBudgetExceeded ? "text-workspace-danger" : "text-workspace-accent")}>{usagePercent}%</span>
              </div>
              <Progress value={isBudgetExceeded ? 100 : usagePercent} className={cn("h-2.5 bg-workspace-subtle [&_[data-slot=progress-indicator]]:bg-workspace-accent", isBudgetExceeded && "[&_[data-slot=progress-indicator]]:bg-workspace-danger")} />
              <div className="mt-5 grid grid-cols-2 divide-x divide-workspace-line border-t border-workspace-line pt-4">
                <div className="pr-3"><p className="workspace-kicker">이번 달 지출 · 예산 대비 {usagePercent}%</p><p className="workspace-amount mt-1 text-xl text-workspace-danger">{formatCurrency(monthlyExpense)}</p></div>
                <div className="pl-4"><p className="workspace-kicker">{isBudgetExceeded ? "초과 금액" : "남은 예산"} · 남은 비율 {isBudgetExceeded ? 0 : remainingPercent}%</p><p className={cn("workspace-amount mt-1 text-xl", isBudgetExceeded ? "text-workspace-danger" : "text-workspace-ink")}>{isBudgetExceeded ? "-" : ""}{formatCurrency(Math.abs(remainingBudget))}</p></div>
              </div>
            </div>
            <div className="workspace-padding border-t border-workspace-line bg-workspace-canvas lg:border-l lg:border-t-0">
              <h2 className="workspace-section-title mb-4">소비 속도</h2>
              <dl className="divide-y divide-workspace-line">
                <div className="flex items-baseline justify-between gap-3 pb-3">
                  <dt><span className="block text-sm text-workspace-muted">일 평균 지출</span><span className="block text-xs text-workspace-muted">{dayOfMonth}일 기준</span></dt>
                  <dd className="workspace-amount text-lg text-workspace-ink">{formatCurrency(dailyAverage)}</dd>
                </div>
                <div className="flex items-baseline justify-between gap-3 py-3">
                  <dt><span className="block text-sm text-workspace-muted">남은 일수</span><span className="block text-xs text-workspace-muted">{daysInMonth}일 중</span></dt>
                  <dd className="workspace-amount text-lg text-workspace-ink">{daysRemaining}일</dd>
                </div>
                <div className="flex items-baseline justify-between gap-3 pt-3">
                  <dt><span className="block text-sm text-workspace-muted">권장 일 예산</span><span className="block text-xs text-workspace-muted">남은 예산 ÷ 남은 일수</span></dt>
                  <dd className="workspace-amount text-lg text-workspace-accent">{formatCurrency(recommendedDailyBudget)}</dd>
                </div>
              </dl>
            </div>
          </div>
        </section>
      )}

      <div className="grid items-start gap-5 xl:grid-cols-[minmax(0,1.25fr)_minmax(0,1fr)]">
        {(hasBudget || !stats) && <BudgetCumulativeLine dailyExpenses={dailyExpenses} budget={stats ? budget : null} daysInMonth={daysInMonth} />}
        <BudgetCategoryBars items={categoryItems} budget={stats ? budget : null} />
      </div>
      <BudgetItemsSection items={budgetItems} monthlyBudget={budget} expenseCategories={expenseCategories} failed={budgetItemsFailed} />
      {hasBudget && (
        <Button variant="ghost" onClick={() => router.push("/settings")} className="workspace-control w-full text-workspace-accent">
          <ArrowUpRight className="size-4" /> 예산 수정하기
        </Button>
      )}
    </div>
  );
}
