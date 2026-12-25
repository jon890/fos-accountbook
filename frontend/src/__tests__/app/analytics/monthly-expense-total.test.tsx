jest.mock("@/lib/client/navigation", () => ({ useNavigationPending: () => false }));
jest.mock("@/actions/dashboard/get-dashboard-stats-action", () => ({ getDashboardStatsAction: jest.fn() }));
jest.mock("@/actions/dashboard/get-monthly-daily-stats-action", () => ({ getMonthlyDailyStatsAction: jest.fn() }));
jest.mock("@/actions/expense/get-expenses-action", () => ({ getExpensesAction: jest.fn() }));
jest.mock("@/app/(authenticated)/analytics/_components/AnalyticsPeriodToggle", () => ({
  AnalyticsPeriodToggle: () => null,
}));

import { getMonthlyDailyStatsAction } from "@/actions/dashboard/get-monthly-daily-stats-action";
import { getExpensesAction } from "@/actions/expense/get-expenses-action";
import { AnalyticsClient } from "@/app/(authenticated)/analytics/_components/AnalyticsClient";
import type { Expense } from "@/types/expense";
import { fireEvent, render, screen } from "@testing-library/react";

// 전체 1500건 가운데 목록으로 받은 1000건
const firstThousand: Expense[] = Array.from({ length: 1000 }, (_, index) => ({
  uuid: `expense-${index}`,
  userUuid: "user-1",
  familyUuid: "family-1",
  categoryUuid: "food",
  category: null,
  amount: 1000,
  refundAmount: 0,
  refundedOn: null,
  netAmount: 1000,
  description: "점심",
  date: "2026-09-10T00:00:00",
  excludeFromBudget: false,
  createdAt: "2026-09-10T00:00:00",
  updatedAt: "2026-09-10T00:00:00",
}));

function renderSeptember() {
  render(
    <AnalyticsClient
      initialYear={2026}
      initialMonth={9}
      initialStats={null}
      initialDailyStats={[
        { date: "2026-09-10", income: 0, expense: 1_000_000 },
        { date: "2026-09-11", income: 0, expense: 500_000 },
      ]}
      initialExpenses={firstThousand}
      initialTotalElements={1500}
      categories={[]}
      familyUuid="family-1"
      period="m1"
      initialBreakdown={null}
      initialTrend={null}
    />,
  );
}

it("지출이 1000건을 넘는 달도 월 지출 합계는 전체를 더한 값이다", () => {
  renderSeptember();

  expect(screen.getByText("₩150만")).toBeInTheDocument();
  expect(screen.getByText("최근 1000건 안에서 골랐어요")).toBeInTheDocument();
});

it("1000건을 넘는 달로 옮겨도 월 지출 합계는 전체를 더한 값이다", async () => {
  jest.mocked(getMonthlyDailyStatsAction).mockResolvedValue({
    success: true,
    data: [{ date: "2026-08-10", income: 0, expense: 2_000_000 }],
  });
  jest.mocked(getExpensesAction).mockResolvedValue({
    success: true,
    data: { items: firstThousand, totalElements: 2000, totalPages: 2, currentPage: 0 },
  });
  renderSeptember();

  fireEvent.click(screen.getByRole("button", { name: "이전 달" }));

  expect(await screen.findByText("₩200만")).toBeInTheDocument();
});

it("같은 달의 지출 합계는 요약 카드와 월별 추이에서 같은 금액으로 보인다", () => {
  render(
    <AnalyticsClient
      initialYear={2026}
      initialMonth={9}
      initialStats={null}
      initialDailyStats={[{ date: "2026-09-10", income: 0, expense: 19_900 }]}
      initialExpenses={[]}
      initialTotalElements={0}
      categories={[]}
      familyUuid="family-1"
      period="m1"
      initialBreakdown={null}
      initialTrend={{
        period: "m1",
        points: [{ year: 2026, month: 9, totalExpense: 19_900 }],
        average: 0,
      }}
    />,
  );

  expect(screen.getAllByText("₩2만")).toHaveLength(2);
  expect(screen.queryByText("₩1만")).not.toBeInTheDocument();
});
