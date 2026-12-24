import { render, screen } from "@testing-library/react";
import AnalyticsPage from "@/app/(authenticated)/analytics/page";
import { serverApiGet } from "@/lib/server/api/client";
import { ServerApiError } from "@/lib/server/api/types";

// 카테고리 분포는 Action 과 Service 를 실제로 거친다. 백엔드 응답만 바꿔 화면에 무엇이 보이는지 본다
jest.mock("@/lib/server/api/client", () => ({ serverApiGet: jest.fn() }));
jest.mock("@/lib/server/auth", () => ({
  auth: jest.fn().mockResolvedValue({ user: { profile: { timezone: "Asia/Seoul" } } }),
}));
jest.mock("@/lib/server/auth/auth-helpers", () => ({
  requireAuth: jest.fn().mockResolvedValue({ user: { profile: { timezone: "Asia/Seoul" } } }),
  getSelectedFamilyUuid: jest.fn().mockResolvedValue("family"),
}));
jest.mock("@/actions/dashboard/get-dashboard-stats-action", () => ({
  getDashboardStatsAction: jest.fn().mockResolvedValue({
    success: true,
    data: { monthlyExpense: 180, monthlyIncome: 0, remainingBudget: 820, budget: 1000, familyMembers: 1, year: 2026, month: 10 },
  }),
}));
jest.mock("@/actions/dashboard/get-monthly-daily-stats-action", () => ({
  getMonthlyDailyStatsAction: jest.fn().mockResolvedValue({ success: true, data: [] }),
}));
jest.mock("@/actions/expense/get-expenses-action", () => ({
  getExpensesAction: jest.fn().mockResolvedValue({
    success: true,
    data: { items: [], totalElements: 0, totalPages: 0, currentPage: 0 },
  }),
}));
jest.mock("@/actions/category/get-categories-action", () => ({
  getFamilyCategoriesAction: jest.fn().mockResolvedValue({ success: true, data: [] }),
}));
jest.mock("@/actions/analytics/get-monthly-trend-action", () => ({
  getMonthlyTrendAction: jest.fn().mockResolvedValue({
    success: true,
    data: { period: "m1", points: [], average: 0 },
  }),
}));
jest.mock("@/actions/recurring-expense", () => ({
  getRecurringExpensesTotalAction: jest.fn().mockResolvedValue({ success: true, data: 0 }),
}));
jest.mock("@/lib/client/navigation", () => ({ useNavigationPending: () => false }));
jest.mock("@/app/(authenticated)/analytics/_components/AnalyticsPeriodToggle", () => ({
  AnalyticsPeriodToggle: () => null,
}));
jest.mock("@/app/(authenticated)/analytics/_components/AnalyticsCategoryDonutChart", () => ({
  __esModule: true,
  default: () => null,
}));
jest.mock("next/navigation", () => ({
  redirect: jest.fn((url: string) => {
    throw new Error(`redirect:${url}`);
  }),
}));

const breakdown = {
  year: 2026,
  month: 10,
  totalExpense: 180,
  items: [
    {
      categoryUuid: "food",
      name: "식비",
      icon: "🍚",
      color: null,
      totalAmount: 180,
      percentage: 100,
      deltaPercent: 35,
      previousAmount: 133,
    },
  ],
};
const twoMonths = {
  points: [
    { year: 2026, month: 9, totalExpense: 150 },
    { year: 2026, month: 10, totalExpense: 180 },
  ],
  average: 165,
};

function mockBackend(categoryResult: unknown, trendResult: unknown) {
  jest.mocked(serverApiGet).mockImplementation(async (path) => {
    const result = path.includes("category-breakdown") ? categoryResult : trendResult;
    if (result instanceof Error) {
      throw result;
    }

    return result as never;
  });
}

async function renderPage() {
  render(await AnalyticsPage({ searchParams: Promise.resolve({}) }));
}

beforeEach(() => {
  jest.useFakeTimers();
  jest.setSystemTime(new Date("2026-10-15T03:00:00Z"));
  jest.spyOn(console, "error").mockImplementation(() => {});
});

afterEach(() => {
  jest.useRealTimers();
  jest.mocked(console.error).mockRestore();
});

it("카테고리 집계 조회가 실패하면 지출 없음 대신 분포 카드에만 실패를 보인다", async () => {
  mockBackend(new ServerApiError("failed", 500), twoMonths);

  await renderPage();

  expect(screen.getByText("카테고리 분포를 불러오지 못했습니다")).toBeInTheDocument();
  expect(screen.queryByText("이번 달 지출 없음")).not.toBeInTheDocument();
  expect(screen.getByText("월별 지출 추이")).toBeInTheDocument();
});

it("지출이 실제로 없는 달은 지출 없음으로 보인다", async () => {
  mockBackend(
    { year: 2026, month: 10, totalExpense: 0, items: [] },
    { points: [], average: 0 },
  );

  await renderPage();

  expect(screen.getByText("이번 달 지출 없음")).toBeInTheDocument();
  expect(screen.queryByText("카테고리 분포를 불러오지 못했습니다")).not.toBeInTheDocument();
});

it("두 집계가 모두 성공하면 지난달과의 차이를 보인다", async () => {
  mockBackend(breakdown, twoMonths);

  await renderPage();

  expect(screen.getByText("10월 지출").parentElement).toHaveTextContent("10월 지출₩180↑ 20%");
});

it("월별 합계만 실패하면 분포와 카테고리별 증감은 그대로 보이고 전체 합계의 차이만 숨긴다", async () => {
  mockBackend(breakdown, new ServerApiError("failed", 500));

  await renderPage();

  expect(screen.getByText("10월 지출").parentElement?.textContent).toBe("10월 지출₩180");
  expect(screen.getAllByText("식비").length).toBeGreaterThan(0);
  expect(screen.getByText("+35%")).toBeInTheDocument();
});

it("카테고리 집계가 500이어도 월별 합계의 인증 만료는 로그인으로 보낸다", async () => {
  mockBackend(new ServerApiError("failed", 500), new ServerApiError("expired", 401));

  await expect(renderPage()).rejects.toThrow("redirect:/auth/signin?error=auth");
});
