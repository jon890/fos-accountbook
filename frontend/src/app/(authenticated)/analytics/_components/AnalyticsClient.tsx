"use client";

import { getDashboardStatsAction } from "@/actions/dashboard/get-dashboard-stats-action";
import { getMonthlyDailyStatsAction } from "@/actions/dashboard/get-monthly-daily-stats-action";
import { getExpensesAction } from "@/actions/expense/get-expenses-action";
import type { DailyTransactionSummary } from "@/actions/dashboard/get-monthly-daily-stats-action";
import type { DashboardStats } from "@/types/dashboard";
import type { Expense } from "@/types/expense";
import type { CategoryResponse } from "@/types/category";
import { ChevronLeft, ChevronRight, TrendingDown, TrendingUp, Wallet } from "lucide-react";
import { toast } from "sonner";
import { startTransition, useState, useMemo } from "react";
import { useNavigationPending } from "@/lib/client/navigation";
import { getDatePartsInTimezone } from "@/lib/utils/date-timezone";
import { AnalyticsPeriodToggle } from "./AnalyticsPeriodToggle";
import { AnalyticsCategoryDonut } from "./AnalyticsCategoryDonut";
import { MonthlyTrendBar } from "./MonthlyTrendBar";
import { CategoryDetailList } from "./CategoryDetailList";
import { AnalyticsTopExpenses } from "./AnalyticsTopExpenses";
import type { AnalyticsPeriod, CategoryBreakdownWithDelta, MonthlyTrend } from "@/types/analytics";

interface AnalyticsClientProps {
  initialYear: number;
  initialMonth: number;
  initialStats: DashboardStats | null;
  initialDailyStats: DailyTransactionSummary[];
  initialExpenses: Expense[];
  initialTotalElements: number;
  categories: CategoryResponse[];
  familyUuid: string;
  period: AnalyticsPeriod;
  initialBreakdown: CategoryBreakdownWithDelta | null;
  initialTrend: MonthlyTrend | null;
  /** 이번 달을 정하는 로그인 세션의 시간대 */
  timezone?: string | null;
}

function formatShortAmount(amount: number) {
  if (amount >= 100_000_000) return `${(amount / 100_000_000).toFixed(1)}억`;
  if (amount >= 10_000) return `${Math.floor(amount / 10_000)}만`;
  return `${amount.toLocaleString()}`;
}

const MONTH_NAMES = ["1월", "2월", "3월", "4월", "5월", "6월", "7월", "8월", "9월", "10월", "11월", "12월"];

export function AnalyticsClient({
  initialYear,
  initialMonth,
  initialStats,
  initialDailyStats,
  initialExpenses,
  initialTotalElements,
  categories,
  familyUuid,
  period,
  initialBreakdown,
  initialTrend,
  timezone,
}: AnalyticsClientProps) {
  const initialView = {
    year: initialYear,
    month: initialMonth,
    stats: initialStats,
    dailyStats: initialDailyStats,
    expenses: initialExpenses,
    totalElements: initialTotalElements,
  };
  const [view, setView] = useState(initialView);
  // 거래를 추가하면 서버가 이번 달 값을 새로 내려준다. 이번 달을 보고 있으면 새 값으로 바꾸고, 지난달이면 그대로 둔다
  const [syncedDailyStats, setSyncedDailyStats] = useState(initialDailyStats);
  if (initialDailyStats !== syncedDailyStats) {
    setSyncedDailyStats(initialDailyStats);
    if (view.year === initialYear && view.month === initialMonth) {
      setView(initialView);
    }
  }
  const { year, month, stats, dailyStats, expenses, totalElements } = view;
  const [isPending, setIsPending] = useState(false);
  const isNavigationPending = useNavigationPending();
  const isBusy = isPending || isNavigationPending;

  // 기기나 서버의 시간대로 정하면 월말과 월초에 조회한 달과 어긋난다
  const today = getDatePartsInTimezone(timezone);
  const isCurrentMonth = year === today.year && month === today.month;

  const handleMonthChange = (direction: "prev" | "next") => {
    let newYear = year;
    let newMonth = month + (direction === "next" ? 1 : -1);

    if (newMonth === 0) { newMonth = 12; newYear -= 1; }
    if (newMonth === 13) { newMonth = 1; newYear += 1; }

    // 미래 이동 차단
    const now = getDatePartsInTimezone(timezone);
    if (newYear > now.year || (newYear === now.year && newMonth > now.month)) return;

    setIsPending(true);
    startTransition(async () => {
      const start = `${newYear}-${String(newMonth).padStart(2, "0")}-01`;
      const lastDay = new Date(newYear, newMonth, 0).getDate();
      const end = `${newYear}-${String(newMonth).padStart(2, "0")}-${String(lastDay).padStart(2, "0")}`;

      const isNewCurrentMonth = newYear === now.year && newMonth === now.month;

      try {
        const [daily, exps, dashboardStats] = await Promise.all([
          getMonthlyDailyStatsAction(newYear, newMonth),
          getExpensesAction({ familyUuid: familyUuid, startDate: start, endDate: end, limit: 1000 }),
          isNewCurrentMonth ? getDashboardStatsAction() : Promise.resolve(null),
        ]);

        // 실패를 빈 값으로 바꾸면 쓴 돈이 0원으로 보인다. 보던 달을 그대로 두고 알린다
        if (!daily.success || !exps.success || (dashboardStats && !dashboardStats.success)) {
          toast.error("데이터를 불러오는데 실패했습니다.");
          return;
        }

        setView({
          year: newYear,
          month: newMonth,
          stats: dashboardStats ? dashboardStats.data : null,
          dailyStats: daily.data,
          expenses: exps.data.items,
          totalElements: exps.data.totalElements,
        });
      } catch {
        toast.error("데이터를 불러오는데 실패했습니다.");
      } finally {
        setIsPending(false);
      }
    });
  };


  // 지출 목록은 1000건까지만 받으므로 더하지 않는다. 서버가 더한 일별 합계를 쓴다 (ADR-F30)
  const totalExpense = useMemo(
    () => dailyStats.reduce((s, d) => s + d.expense, 0),
    [dailyStats]
  );
  const totalIncome = useMemo(
    () => dailyStats.reduce((s, d) => s + d.income, 0),
    [dailyStats]
  );

  const budget = isCurrentMonth ? (stats?.budget ?? 0) : 0;
  const remainingBudget = isCurrentMonth ? (stats?.remainingBudget ?? 0) : 0;

  const isNextDisabled =
    year > today.year || (year === today.year && month >= today.month);

  return (
    <div
      aria-busy={isNavigationPending}
      className={`space-y-4 transition-opacity duration-200 ${isBusy ? "pointer-events-none opacity-60" : ""}`}
    >
      {/* 헤더: 기간 토글 + 월 선택기 */}
      <div className="flex items-center justify-between flex-wrap gap-2">
        <div className="flex items-center gap-3">
          <h1 className="text-lg font-bold text-fg">분석</h1>
          <AnalyticsPeriodToggle period={period} />
        </div>
        <div className="flex items-center gap-2 bg-bg-elev rounded-xl border border-border shadow-[var(--shadow-subtle)] px-1 py-1">
          <button
            onClick={() => handleMonthChange("prev")}
            aria-label="이전 달"
            className="p-1.5 rounded-lg hover:bg-bg-muted transition-colors text-fg-muted hover:text-fg"
          >
            <ChevronLeft className="w-4 h-4" />
          </button>
          <span className="text-sm font-semibold text-fg min-w-[72px] text-center">
            {year}년 {MONTH_NAMES[month - 1]}
          </span>
          <button
            onClick={() => handleMonthChange("next")}
            aria-label="다음 달"
            disabled={isNextDisabled}
            className="p-1.5 rounded-lg hover:bg-bg-muted transition-colors text-fg-muted hover:text-fg disabled:opacity-30 disabled:cursor-not-allowed"
          >
            <ChevronRight className="w-4 h-4" />
          </button>
        </div>
      </div>

      {/* 요약 카드 3개 */}
      <div className="grid grid-cols-3 gap-2">
        <div className="gradient-expense rounded-2xl p-3 text-expense-fg">
          <div className="flex items-center gap-1 mb-2 opacity-80">
            <TrendingDown className="w-3.5 h-3.5" />
            <span className="text-[11px] font-medium">지출</span>
          </div>
          <p className="text-base font-bold leading-tight">
            ₩{formatShortAmount(totalExpense)}
          </p>
        </div>
        <div className="gradient-income rounded-2xl p-3 text-income-fg">
          <div className="flex items-center gap-1 mb-2 opacity-80">
            <TrendingUp className="w-3.5 h-3.5" />
            <span className="text-[11px] font-medium">수입</span>
          </div>
          <p className="text-base font-bold leading-tight">
            ₩{formatShortAmount(totalIncome)}
          </p>
        </div>
        <div className="gradient-primary rounded-2xl p-3 text-brand-fg">
          <div className="flex items-center gap-1 mb-2 opacity-80">
            <Wallet className="w-3.5 h-3.5" />
            <span className="text-[11px] font-medium">{isCurrentMonth ? "잔여예산" : "예산"}</span>
          </div>
          <p className="text-base font-bold leading-tight">
            {isCurrentMonth && budget > 0
              ? `₩${formatShortAmount(remainingBudget)}`
              : <span className="text-sm opacity-70">-</span>}
          </p>
        </div>
      </div>

      {/* 카테고리 분포 + 월별 추이 (plan006) */}
      <div className="grid grid-cols-1 md:grid-cols-[1fr_1.2fr] gap-4">
        {initialBreakdown ? (
          <AnalyticsCategoryDonut breakdown={initialBreakdown} />
        ) : (
          <div className="bg-bg-elev rounded-[var(--radius-xl)] p-4 shadow-[var(--shadow-default)]">
            <div className="h-24 flex items-center justify-center text-fg-subtle text-sm">
              카테고리 분포를 불러오지 못했습니다
            </div>
          </div>
        )}
        {initialTrend ? (
          <MonthlyTrendBar trend={initialTrend} />
        ) : (
          <div className="bg-bg-elev rounded-[var(--radius-xl)] p-4 shadow-[var(--shadow-default)]">
            <div className="h-24 flex items-center justify-center text-fg-subtle text-sm">
              월별 추이를 불러오지 못했습니다
            </div>
          </div>
        )}
      </div>

      {/* 카테고리 상세 (progress + 전월 delta) */}
      {initialBreakdown && initialBreakdown.items.length > 0 && (
        <CategoryDetailList
          items={initialBreakdown.items}
          totalExpense={initialBreakdown.totalExpense}
        />
      )}

      <AnalyticsTopExpenses
        expenses={expenses}
        categories={categories}
        totalElements={totalElements}
      />
    </div>
  );
}
