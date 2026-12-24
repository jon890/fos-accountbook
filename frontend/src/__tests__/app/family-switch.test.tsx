/**
 * 가족을 바꾸면 router.refresh() 가 같은 화면을 새 props 로 다시 그린다.
 * 화면이 처음 받은 값을 state 로 들고 있으면 이전 가족의 값이 남는다.
 */

jest.mock("next/navigation", () => ({ redirect: jest.fn() }));
jest.mock("@/lib/client/navigation", () => ({
  useAppRouter: () => ({ push: jest.fn(), replace: jest.fn(), refresh: jest.fn(), isPending: false }),
  useNavigationPending: () => false,
}));
jest.mock("@/lib/server/auth", () => ({ auth: jest.fn() }));
jest.mock("@/lib/server/auth/auth-helpers", () => ({ getSelectedFamilyUuid: jest.fn() }));
jest.mock("@/actions/family/get-selected-family-action", () => ({ getSelectedFamilyAction: jest.fn() }));
jest.mock("@/actions/family/get-families-action", () => ({ getFamiliesAction: jest.fn() }));
jest.mock("@/actions/category/get-categories-action", () => ({ getFamilyCategoriesAction: jest.fn() }));
jest.mock("@/actions/notification/get-notifications-action", () => ({ getNotificationsAction: jest.fn() }));
jest.mock("@/actions/notification/mark-all-notifications-read-action", () => ({
  markAllNotificationsReadAction: jest.fn(),
}));
jest.mock("@/actions/dashboard/get-dashboard-stats-action", () => ({ getDashboardStatsAction: jest.fn() }));
jest.mock("@/actions/dashboard/get-monthly-daily-stats-action", () => ({ getMonthlyDailyStatsAction: jest.fn() }));
jest.mock("@/actions/expense/get-expenses-action", () => ({ getExpensesAction: jest.fn() }));
jest.mock("@/actions/analytics/get-category-breakdown-with-delta-action", () => ({
  getCategoryBreakdownWithDeltaAction: jest.fn(),
}));
jest.mock("@/actions/analytics/get-monthly-trend-action", () => ({ getMonthlyTrendAction: jest.fn() }));
jest.mock("@/actions/recurring-expense", () => ({ getRecurringExpensesTotalAction: jest.fn() }));
jest.mock("@/app/(authenticated)/analytics/_components/AnalyticsPeriodToggle", () => ({
  AnalyticsPeriodToggle: () => null,
}));
jest.mock("@/app/(authenticated)/analytics/_components/AnalyticsCategoryDonut", () => ({
  AnalyticsCategoryDonut: () => null,
}));
jest.mock("@/app/(authenticated)/analytics/_components/MonthlyTrendBar", () => ({ MonthlyTrendBar: () => null }));
jest.mock("@/app/(authenticated)/analytics/_components/AnalyticsTopExpenses", () => ({
  AnalyticsTopExpenses: () => null,
}));
jest.mock("@/components/notifications/NotificationItem", () => ({
  NotificationItem: ({ notification }: { notification: { title: string } }) => <p>{notification.title}</p>,
}));
jest.mock("@/app/(authenticated)/categories/_components/CategoryList", () => ({
  CategoryList: ({ categories }: { categories: { uuid: string; name: string }[] }) => (
    <ul>
      {categories.map((category) => (
        <li key={category.uuid}>{category.name}</li>
      ))}
    </ul>
  ),
}));
jest.mock("@/app/(authenticated)/categories/_components/AddCategoryDialog", () => ({ AddCategoryDialog: () => null }));
jest.mock("@/app/(authenticated)/categories/_components/EditCategoryDialog", () => ({
  EditCategoryDialog: () => null,
}));

import { getCategoryBreakdownWithDeltaAction } from "@/actions/analytics/get-category-breakdown-with-delta-action";
import { getMonthlyTrendAction } from "@/actions/analytics/get-monthly-trend-action";
import { getFamilyCategoriesAction } from "@/actions/category/get-categories-action";
import { getDashboardStatsAction } from "@/actions/dashboard/get-dashboard-stats-action";
import { getMonthlyDailyStatsAction } from "@/actions/dashboard/get-monthly-daily-stats-action";
import { getExpensesAction } from "@/actions/expense/get-expenses-action";
import { getFamiliesAction } from "@/actions/family/get-families-action";
import { getSelectedFamilyAction } from "@/actions/family/get-selected-family-action";
import { getNotificationsAction } from "@/actions/notification/get-notifications-action";
import { getRecurringExpensesTotalAction } from "@/actions/recurring-expense";
import AnalyticsPage from "@/app/(authenticated)/analytics/page";
import CategoriesPage from "@/app/(authenticated)/categories/page";
import NotificationsPage from "@/app/(authenticated)/notifications/page";
import { auth } from "@/lib/server/auth";
import { getSelectedFamilyUuid } from "@/lib/server/auth/auth-helpers";
import { render, screen } from "@testing-library/react";

function selectFamily(familyUuid: string) {
  jest.mocked(getSelectedFamilyUuid).mockResolvedValue(familyUuid);
  jest.mocked(getSelectedFamilyAction).mockResolvedValue({ success: true, data: familyUuid });
}

describe("가족을 바꾼 뒤의 화면", () => {
  beforeEach(() => {
    (auth as jest.Mock).mockResolvedValue({ user: { profile: { timezone: "Asia/Seoul" } } });
    jest.mocked(getFamiliesAction).mockResolvedValue({ success: true, data: [] });
  });

  it("알림 화면은 이전 가족의 알림을 남기지 않는다", async () => {
    jest.mocked(getNotificationsAction).mockImplementation(async (familyUuid) => ({
      success: true,
      data: {
        notifications: [
          {
            notificationUuid: `${familyUuid}-notification`,
            familyUuid,
            userUuid: null,
            type: "BUDGET_50_EXCEEDED",
            typeDisplayName: "예산",
            title: `${familyUuid} 알림`,
            message: "",
            referenceUuid: null,
            referenceType: null,
            yearMonth: "2026-10",
            isRead: false,
            createdAt: "2026-10-01T00:00:00Z",
          },
        ],
        unreadCount: 1,
        totalCount: 1,
      },
    }));
    const page = () => NotificationsPage({ searchParams: Promise.resolve({}) });

    selectFamily("family-1");
    const view = render(await page());
    expect(screen.getByText("family-1 알림")).toBeInTheDocument();

    selectFamily("family-2");
    view.rerender(await page());

    expect(screen.getByText("family-2 알림")).toBeInTheDocument();
    expect(screen.queryByText("family-1 알림")).not.toBeInTheDocument();
  });

  it("카테고리 화면은 이전 가족의 카테고리를 남기지 않는다", async () => {
    jest.mocked(getFamilyCategoriesAction).mockImplementation(async (familyUuid = "") => ({
      success: true,
      data: [
        {
          uuid: `${familyUuid}-category`,
          familyUuid,
          type: "EXPENSE",
          name: `${familyUuid} 식비`,
          icon: null,
          createdAt: "2026-10-01T00:00:00Z",
          updatedAt: "2026-10-01T00:00:00Z",
        },
      ],
    }));

    selectFamily("family-1");
    const view = render(await CategoriesPage());
    expect(screen.getByText("family-1 식비")).toBeInTheDocument();

    selectFamily("family-2");
    view.rerender(await CategoriesPage());

    expect(screen.getByText("family-2 식비")).toBeInTheDocument();
    expect(screen.queryByText("family-1 식비")).not.toBeInTheDocument();
  });

  it("분석 화면은 이전 가족의 월 수입을 남기지 않는다", async () => {
    let income = 0;
    jest.mocked(getMonthlyDailyStatsAction).mockImplementation(async () => ({
      success: true,
      data: [{ date: "2026-10-01", income, expense: 0 }],
    }));
    jest.mocked(getDashboardStatsAction).mockResolvedValue({
      success: true,
      data: { monthlyExpense: 0, monthlyIncome: 0, remainingBudget: 0, budget: 0, familyMembers: 1, year: 2026, month: 10 },
    });
    jest.mocked(getExpensesAction).mockResolvedValue({
      success: true,
      data: { items: [], totalElements: 0, totalPages: 0, currentPage: 0 },
    });
    jest.mocked(getFamilyCategoriesAction).mockResolvedValue({ success: true, data: [] });
    jest.mocked(getCategoryBreakdownWithDeltaAction).mockResolvedValue({
      success: true,
      data: { year: 2026, month: 10, totalExpense: 0, totalDelta: null, items: [] },
    });
    jest.mocked(getMonthlyTrendAction).mockResolvedValue({
      success: true,
      data: { period: "m1", points: [], average: 0 },
    });
    jest.mocked(getRecurringExpensesTotalAction).mockResolvedValue({ success: true, data: 0 });
    const page = () => AnalyticsPage({ searchParams: Promise.resolve({}) });

    selectFamily("family-1");
    income = 10000;
    const view = render(await page());
    expect(screen.getByText("₩1만")).toBeInTheDocument();

    selectFamily("family-2");
    income = 20000;
    view.rerender(await page());

    expect(screen.getByText("₩2만")).toBeInTheDocument();
    expect(screen.queryByText("₩1만")).not.toBeInTheDocument();
  });
});
