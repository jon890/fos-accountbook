/**
 * 분석 페이지 — Server Component
 * 월별 지출/수입 통계 및 카테고리 분석
 */

import { getDashboardStatsAction } from "@/actions/dashboard/get-dashboard-stats-action";
import { getMonthlyDailyStatsAction } from "@/actions/dashboard/get-monthly-daily-stats-action";
import { getExpensesAction } from "@/actions/expense/get-expenses-action";
import { getFamilyCategoriesAction } from "@/actions/category/get-categories-action";
import { getCategoryBreakdownWithDeltaAction } from "@/actions/analytics/get-category-breakdown-with-delta-action";
import { getMonthlyTrendAction } from "@/actions/analytics/get-monthly-trend-action";
import { getSelectedFamilyUuid } from "@/lib/server/auth/auth-helpers";
import { auth } from "@/lib/server/auth";
import { getRecurringExpensesTotalAction } from "@/actions/recurring-expense";
import { BudgetHeroCard } from "@/components/dashboard/BudgetHeroCard";
import { IncomeExpenseStats } from "@/components/dashboard/IncomeExpenseStats";
import { handleActionError } from "@/lib/server/action-result-handler";
import type { ActionResult } from "@/lib/errors";
import { getDatePartsInTimezone } from "@/lib/utils/date-timezone";
import { formatCurrency } from "@/lib/utils/format";
import Link from "next/link";
import { ChevronRight } from "lucide-react";
import { redirect } from "next/navigation";
import { AnalyticsClient } from "./_components/AnalyticsClient";

import { ANALYTICS_PERIODS, type AnalyticsPeriod } from "@/types/analytics";

interface AnalyticsSearchParams {
  period?: string;
}

function parsePeriod(raw: string | undefined): AnalyticsPeriod {
  return (ANALYTICS_PERIODS as readonly string[]).includes(raw ?? "")
    ? (raw as AnalyticsPeriod)
    : "m1";
}

function getAnalyticsData<T>(result: ActionResult<T>): T {
  if (result.success) {
    return result.data;
  }

  throw new Error(result.error.message);
}

export default async function AnalyticsPage({
  searchParams,
}: {
  searchParams: Promise<AnalyticsSearchParams>;
}) {
  const resolved = await searchParams;
  const period = parsePeriod(resolved.period);
  const session = await auth();
  if (!session) redirect("/auth/signin");

  const familyUuid = await getSelectedFamilyUuid();
  if (!familyUuid) redirect("/");

  const { year, month, day } = getDatePartsInTimezone(session.user.profile?.timezone);

  const startDate = `${year}-${String(month).padStart(2, "0")}-01`;
  const lastDay = new Date(year, month, 0).getDate();
  const endDate = `${year}-${String(month).padStart(2, "0")}-${String(lastDay).padStart(2, "0")}`;

  const [statsResult, dailyResult, expensesResult, categoriesResult, breakdownResult, trendResult, recurringResult] = await Promise.all([
    getDashboardStatsAction(),
    getMonthlyDailyStatsAction(year, month),
    getExpensesAction({ familyUuid: familyUuid, startDate, endDate, limit: 1000 }),
    getFamilyCategoriesAction(familyUuid),
    getCategoryBreakdownWithDeltaAction(year, month),
    getMonthlyTrendAction(period, year, month),
    getRecurringExpensesTotalAction(),
  ]);

  const results: ActionResult<unknown>[] = [
    statsResult,
    dailyResult,
    expensesResult,
    categoriesResult,
    breakdownResult,
    trendResult,
    recurringResult,
  ];
  for (const result of results) {
    if (result.success) continue;

    const isAuthError = result.error.code === "A001" || result.error.code === "A002";
    if (isAuthError) {
      handleActionError(result);
    }
  }

  const stats = getAnalyticsData(statsResult);
  const daily = getAnalyticsData(dailyResult);
  const expenses = getAnalyticsData(expensesResult);
  const categories = getAnalyticsData(categoriesResult);
  // 분포와 추이는 실패하면 그 카드에만 실패 문구를 보인다
  const breakdown = breakdownResult.success ? breakdownResult.data : null;
  const trend = trendResult.success ? trendResult.data : null;
  const recurringTotal = getAnalyticsData(recurringResult);
  const daysRemaining = Math.max(0, lastDay - day);

  return (
    <div data-workspace-view="analytics" className="space-y-6 md:space-y-8">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <p className="workspace-kicker mb-1">가계부 · 소비 흐름</p>
          <h1 className="workspace-page-title">분석</h1>
          <p className="mt-1 text-sm text-workspace-muted">수입과 지출, 소비 패턴을 한눈에</p>
        </div>
        <p className="num text-sm text-workspace-muted">{year}년 {month}월</p>
      </div>
      <section aria-labelledby="current-month-heading" className="workspace-panel overflow-hidden">
        <div className="workspace-padding border-b border-workspace-line">
          <h2 id="current-month-heading" className="workspace-section-title">이번 달 현황</h2>
        </div>
        <div className="grid lg:grid-cols-[minmax(0,1.2fr)_minmax(0,1fr)]">
          <Link href="/budget" className="workspace-padding block focus-visible:outline-2 focus-visible:outline-workspace-accent" aria-label="예산 보기">
            <BudgetHeroCard remainingBudget={stats.remainingBudget} monthlyExpense={stats.monthlyExpense} budget={stats.budget} daysRemaining={daysRemaining} />
          </Link>
          <div className="workspace-padding space-y-5 border-t border-workspace-line bg-workspace-canvas lg:border-l lg:border-t-0">
            <IncomeExpenseStats monthlyIncome={stats.monthlyIncome} monthlyExpense={stats.monthlyExpense} />
            <Link href="/transactions?tab=recurring" className="flex items-center justify-between gap-3 border-t border-workspace-line pt-4 focus-visible:outline-2 focus-visible:outline-workspace-accent">
              <p className="text-sm text-workspace-muted">이달 고정비</p>
              <p className="workspace-amount flex items-center gap-2 text-lg text-workspace-ink">{formatCurrency(recurringTotal)} <ChevronRight aria-hidden="true" className="size-4 text-workspace-muted" /></p>
            </Link>
          </div>
        </div>
      </section>
      <AnalyticsClient
        // 화면이 처음 받은 값을 state 로 들고 있다. 가족이 바뀌면 새로 만들어 이전 가족의 값을 남기지 않는다
        key={familyUuid}
        initialYear={year}
        initialMonth={month}
        initialStats={stats}
        initialDailyStats={daily}
        initialExpenses={expenses.items}
        initialTotalElements={expenses.totalElements}
        categories={categories}
        familyUuid={familyUuid}
        period={period}
        initialBreakdown={breakdown}
        initialTrend={trend}
        timezone={session.user.profile?.timezone}
      />
    </div>
  );
}
