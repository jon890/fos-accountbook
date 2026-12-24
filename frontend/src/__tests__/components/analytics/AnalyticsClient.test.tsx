jest.mock("@/lib/client/navigation", () => ({
  useNavigationPending: jest.fn(),
}));
jest.mock("sonner", () => ({ toast: { error: jest.fn() } }));
jest.mock("@/actions/dashboard/get-dashboard-stats-action", () => ({ getDashboardStatsAction: jest.fn() }));
jest.mock("@/actions/dashboard/get-monthly-daily-stats-action", () => ({ getMonthlyDailyStatsAction: jest.fn() }));
jest.mock("@/actions/expense/get-expenses-action", () => ({ getExpensesAction: jest.fn() }));
jest.mock("@/app/(authenticated)/analytics/_components/AnalyticsPeriodToggle", () => ({ AnalyticsPeriodToggle: () => <div /> }));
jest.mock("@/app/(authenticated)/analytics/_components/AnalyticsCategoryDonut", () => ({ AnalyticsCategoryDonut: () => <div /> }));
jest.mock("@/app/(authenticated)/analytics/_components/MonthlyTrendBar", () => ({ MonthlyTrendBar: () => <div /> }));
jest.mock("@/app/(authenticated)/analytics/_components/CategoryDetailList", () => ({ CategoryDetailList: () => <div /> }));

import { AnalyticsClient } from "@/app/(authenticated)/analytics/_components/AnalyticsClient";
import { getDashboardStatsAction } from "@/actions/dashboard/get-dashboard-stats-action";
import {
  getMonthlyDailyStatsAction,
  type DailyTransactionSummary,
} from "@/actions/dashboard/get-monthly-daily-stats-action";
import { getExpensesAction } from "@/actions/expense/get-expenses-action";
import { useNavigationPending } from "@/lib/client/navigation";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { toast } from "sonner";

const defaultProps = {
  initialYear: 2026,
  initialMonth: 9,
  initialStats: null,
  initialDailyStats: [],
  initialExpenses: [],
  initialTotalElements: 0,
  categories: [],
  familyUuid: "family-1",
  period: "m1" as const,
  initialBreakdown: null,
  initialTrend: null,
};

describe("AnalyticsClient", () => {
  beforeEach(() => {
    jest.mocked(useNavigationPending).mockReturnValue(false);
  });

  it("기간 전환 중 본문을 흐리게 하고 aria-busy를 표시한다", () => {
    jest.mocked(useNavigationPending).mockReturnValue(true);
    const { container } = render(<AnalyticsClient {...defaultProps} />);

    expect(container.firstChild).toHaveAttribute("aria-busy", "true");
    expect(container.firstChild).toHaveClass("opacity-60", "pointer-events-none");
  });

  it("월 이동 뒤 받은 전체 건수로 최근 1000건 안내를 갱신한다", async () => {
    jest.mocked(getMonthlyDailyStatsAction).mockResolvedValue({ success: true, data: [] });
    jest.mocked(getDashboardStatsAction).mockResolvedValue({
      success: true,
      data: {
        monthlyExpense: 0,
        monthlyIncome: 0,
        remainingBudget: 0,
        budget: 0,
        familyMembers: 1,
        year: 2026,
        month: 10,
      },
    });
    jest.mocked(getExpensesAction).mockResolvedValue({
      success: true,
      data: {
        items: [{
          uuid: "expense-1",
          userUuid: "user-1",
          familyUuid: "family-1",
          categoryUuid: "food",
          category: null,
          amount: 30000,
          refundAmount: 0,
          refundedOn: null,
          netAmount: 30000,
          description: "점심",
          date: "2026-08-10T12:00:00.000Z",
          excludeFromBudget: false,
          createdAt: "2026-08-10T12:00:00.000Z",
          updatedAt: "2026-08-10T12:00:00.000Z",
        }],
        totalElements: 1001,
        totalPages: 2,
        currentPage: 0,
      },
    });

    const thousandInitialExpenses = Array.from({ length: 1000 }, (_, index) => ({
      uuid: `initial-expense-${index}`,
      userUuid: "user-1",
      familyUuid: "family-1",
      categoryUuid: "food",
      category: null,
      amount: 10000,
      refundAmount: 0,
      refundedOn: null,
      netAmount: 10000,
      description: "초기 지출",
      date: "2026-09-10T12:00:00.000Z",
      excludeFromBudget: false,
      createdAt: "2026-09-10T12:00:00.000Z",
      updatedAt: "2026-09-10T12:00:00.000Z",
    }));

    render(<AnalyticsClient {...defaultProps} initialExpenses={thousandInitialExpenses} initialTotalElements={1000} />);

    expect(screen.queryByText("최근 1000건 안에서 골랐어요")).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "이전 달" }));

    await waitFor(() => {
      expect(screen.getByText("최근 1000건 안에서 골랐어요")).toBeInTheDocument();
    });
  });

  it("월 이동 중 조회가 실패하면 0원으로 바꾸지 않고 보던 달을 유지한 채 알린다", async () => {
    jest.mocked(getMonthlyDailyStatsAction).mockResolvedValue({
      success: false,
      error: { code: "C003", message: "서버 오류" },
    });
    jest.mocked(getExpensesAction).mockResolvedValue({
      success: true,
      data: { items: [], totalElements: 0, totalPages: 0, currentPage: 0 },
    });
    render(<AnalyticsClient {...defaultProps} initialDailyStats={[dailyIncome(30000)]} />);

    fireEvent.click(screen.getByRole("button", { name: "이전 달" }));

    await waitFor(() => {
      expect(toast.error).toHaveBeenCalledWith("데이터를 불러오는데 실패했습니다.");
    });
    expect(screen.getByText("2026년 9월")).toBeInTheDocument();
    expect(screen.getByText("₩3만")).toBeInTheDocument();
  });

  it("분석 화면에서 거래를 추가하면 요약 금액이 새로 받은 값으로 바뀐다", () => {
    const view = render(<AnalyticsClient {...defaultProps} initialDailyStats={[dailyIncome(30000)]} />);

    view.rerender(<AnalyticsClient {...defaultProps} initialDailyStats={[dailyIncome(50000)]} />);

    expect(screen.getByText("₩5만")).toBeInTheDocument();
  });

  it("지난달을 보는 동안 새 값을 받아도 보던 달을 유지한다", async () => {
    jest.mocked(getMonthlyDailyStatsAction).mockResolvedValue({ success: true, data: [dailyIncome(70000)] });
    jest.mocked(getExpensesAction).mockResolvedValue({
      success: true,
      data: { items: [], totalElements: 0, totalPages: 0, currentPage: 0 },
    });
    const view = render(<AnalyticsClient {...defaultProps} initialDailyStats={[dailyIncome(30000)]} />);
    fireEvent.click(screen.getByRole("button", { name: "이전 달" }));
    expect(await screen.findByText("2026년 8월")).toBeInTheDocument();

    view.rerender(<AnalyticsClient {...defaultProps} initialDailyStats={[dailyIncome(50000)]} />);

    expect(screen.getByText("2026년 8월")).toBeInTheDocument();
    expect(screen.getByText("₩7만")).toBeInTheDocument();
  });
});

function dailyIncome(income: number): DailyTransactionSummary {
  return { date: "2026-09-10", income, expense: 0 };
}
