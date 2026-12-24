import { getDatePartsInTimezone } from "@/lib/utils/date-timezone";
import { getBudgetItemsAction } from "@/actions/budget-item/get-budget-items-action";
import { getFamilyCategoriesAction } from "@/actions/category/get-categories-action";
import { getDashboardStatsAction } from "@/actions/dashboard/get-dashboard-stats-action";
import { getMonthlyCategoryBreakdownAction } from "@/actions/dashboard/get-monthly-category-breakdown-action";
import {
  getMonthlyDailyStatsAction,
  type DailyTransactionSummary,
} from "@/actions/dashboard/get-monthly-daily-stats-action";
import { BudgetClient } from "@/app/(authenticated)/budget/_components/BudgetClient";
import { getActionDataOrDefault } from "@/lib/server/action-result-handler";
import { auth } from "@/lib/server/auth";
import { getSelectedFamilyUuid } from "@/lib/server/auth/auth-helpers";
import type { BudgetItem } from "@/types/budget-item";
import type { CategoryResponse } from "@/types/category";
import type { DashboardStats, MonthlyCategoryBreakdown } from "@/types/dashboard";
import { redirect } from "next/navigation";

export default async function BudgetPage() {
  const session = await auth();
  if (!session) {
    redirect("/auth/signin");
  }

  const selectedFamilyUuid = await getSelectedFamilyUuid();
  if (!selectedFamilyUuid) {
    redirect("/");
  }

  const { year, month, day } = getDatePartsInTimezone(session.user.profile?.timezone);

  const [
    statsResult,
    dailyResult,
    breakdownResult,
    budgetItemsResult,
    categoriesResult,
  ] = await Promise.all([
    getDashboardStatsAction(),
    getMonthlyDailyStatsAction(year, month),
    getMonthlyCategoryBreakdownAction(),
    getBudgetItemsAction(),
    getFamilyCategoriesAction(),
  ]);

  // 실패를 0 이나 빈 배열로 바꾸면 쓴 돈이 없는 달로 읽힌다. null 로 넘겨 그 구역만 실패 문구를 보인다.
  // 인증 실패는 getActionDataOrDefault 가 로그인으로 보낸다
  const stats = getActionDataOrDefault<DashboardStats | null>(statsResult, null);
  const daily = getActionDataOrDefault<DailyTransactionSummary[] | null>(
    dailyResult,
    null
  );
  const breakdown = getActionDataOrDefault<MonthlyCategoryBreakdown | null>(
    breakdownResult,
    null
  );

  const budgetItems = getActionDataOrDefault<BudgetItem[] | null>(
    budgetItemsResult,
    null
  );
  const categories = getActionDataOrDefault<CategoryResponse[] | null>(
    categoriesResult,
    null
  );

  return (
    <BudgetClient
      stats={stats}
      year={stats?.year ?? year}
      month={stats?.month ?? month}
      day={day}
      dailyExpenses={daily}
      categoryItems={breakdown?.items ?? null}
      budgetItems={budgetItems ?? []}
      expenseCategories={(categories ?? []).filter(
        (category) => category.type === "EXPENSE"
      )}
      budgetItemsFailed={budgetItems === null || categories === null}
    />
  );
}
