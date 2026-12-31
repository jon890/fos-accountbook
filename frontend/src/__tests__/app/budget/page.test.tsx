import { render, screen } from "@testing-library/react";
import BudgetPage from "@/app/(authenticated)/budget/page";
import { auth } from "@/lib/server/auth";
import { getDashboardStatsAction } from "@/actions/dashboard/get-dashboard-stats-action";
import { getMonthlyCategoryBreakdownAction } from "@/actions/dashboard/get-monthly-category-breakdown-action";
import { getMonthlyDailyStatsAction } from "@/actions/dashboard/get-monthly-daily-stats-action";
import { getBudgetItemsAction } from "@/actions/budget-item/get-budget-items-action";
import { getFamilyCategoriesAction } from "@/actions/category/get-categories-action";

jest.mock("@/lib/server/auth", () => ({ auth: jest.fn() }));
jest.mock("@/lib/server/auth/auth-helpers", () => ({ getSelectedFamilyUuid: jest.fn().mockResolvedValue("family") }));
jest.mock("@/actions/dashboard/get-dashboard-stats-action", () => ({ getDashboardStatsAction: jest.fn() }));
jest.mock("@/actions/dashboard/get-monthly-category-breakdown-action", () => ({ getMonthlyCategoryBreakdownAction: jest.fn() }));
jest.mock("@/actions/dashboard/get-monthly-daily-stats-action", () => ({ getMonthlyDailyStatsAction: jest.fn() }));
jest.mock("@/actions/budget-item/get-budget-items-action", () => ({ getBudgetItemsAction: jest.fn() }));
jest.mock("@/actions/budget-item/create-budget-item-action", () => ({ createBudgetItemAction: jest.fn() }));
jest.mock("@/actions/budget-item/update-budget-item-action", () => ({ updateBudgetItemAction: jest.fn() }));
jest.mock("@/actions/budget-item/delete-budget-item-action", () => ({ deleteBudgetItemAction: jest.fn() }));
jest.mock("@/actions/category/get-categories-action", () => ({ getFamilyCategoriesAction: jest.fn() }));
jest.mock("@/hooks/useMediaQuery", () => ({ useMediaQuery: jest.fn().mockReturnValue(true) }));
jest.mock("@/app/(authenticated)/budget/_components/BudgetCumulativeLineChart", () => ({
  __esModule: true,
  default: () => null,
}));
jest.mock("next/navigation", () => ({
  useRouter: () => ({ push: jest.fn() }),
  redirect: jest.fn((url: string) => {
    throw new Error(`redirect:${url}`);
  }),
}));

beforeEach(() => {
  jest.clearAllMocks();
  jest.useFakeTimers();
  jest.setSystemTime(new Date("2026-09-30T16:00:00Z"));
  (auth as jest.Mock).mockResolvedValue({ user: { profile: { timezone: "Asia/Seoul" } } });
  jest.mocked(getDashboardStatsAction).mockResolvedValue({ success: false, error: { code: "C001", message: "조회 실패" } });
  jest.mocked(getMonthlyCategoryBreakdownAction).mockResolvedValue({ success: false, error: { code: "C001", message: "조회 실패" } });
  jest.mocked(getMonthlyDailyStatsAction).mockResolvedValue({ success: true, data: [] });
  jest.mocked(getBudgetItemsAction).mockResolvedValue({ success: true, data: [] });
  jest.mocked(getFamilyCategoriesAction).mockResolvedValue({ success: true, data: [] });
  jest.spyOn(console, "error").mockImplementation(() => {});
});

afterEach(() => {
  jest.useRealTimers();
  jest.restoreAllMocks();
});

it.each([
  ["Asia/Seoul", 10],
  ["America/New_York", 9],
  ["invalid", 10],
  [undefined, 10],
])("시간대 %s의 현재 월로 예산을 조회하고 실패 기본값에도 사용한다", async (timezone, month) => {
  (auth as jest.Mock).mockResolvedValue({ user: { profile: { timezone } } });
  render(await BudgetPage());
  expect(getMonthlyDailyStatsAction).toHaveBeenCalledWith(2026, month);
  expect(screen.getByText(`2026년 ${month}월`)).toBeInTheDocument();
});

it("통계 성공 응답의 예산 연월을 유지한다", async () => {
  jest.mocked(getDashboardStatsAction).mockResolvedValue({ success: true, data: { year: 2026, month: 10, budget: 100, monthlyExpense: 10, monthlyIncome: 20, remainingBudget: 90, familyMembers: 1 } });
  render(await BudgetPage());
  expect(screen.getByText("2026년 10월")).toBeInTheDocument();
});

it.each([
  ["Asia/Seoul", 10, 1, 30, "₩3,000", "₩3,000"],
  ["America/New_York", 9, 30, 0, "₩100", "₩0"],
])("시간대 %s의 날짜로 실제 예산 화면의 남은 일수와 일 예산을 계산한다", async (timezone, month, day, remainingDays, dailyAverage, recommended) => {
  (auth as jest.Mock).mockResolvedValue({ user: { profile: { timezone } } });
  jest.mocked(getDashboardStatsAction).mockResolvedValue({
    success: true,
    data: {
      year: 2026,
      month,
      budget: 93000,
      monthlyExpense: 3000,
      monthlyIncome: 0,
      remainingBudget: 90000,
      familyMembers: 1,
    },
  });

  render(await BudgetPage());

  expect(screen.getByText(`2026년 ${month}월`)).toBeInTheDocument();
  expect(screen.getByText("총 예산 ₩93,000")).toBeInTheDocument();
  expect(screen.getByText(`${remainingDays}일 남음`)).toBeInTheDocument();
  expect(screen.getByText("일 평균 지출").closest("dt")!.parentElement).toHaveTextContent(dailyAverage);
  expect(screen.getByText(`${day}일 기준`)).toBeInTheDocument();
  expect(screen.getByText("남은 일수").closest("dt")!.parentElement).toHaveTextContent(`${remainingDays}일`);
  expect(screen.getByText("권장 일 예산").closest("dt")!.parentElement).toHaveTextContent(recommended);
});

const failure = { success: false as const, error: { code: "C001" as const, message: "조회 실패" } };
const octoberStats = {
  success: true as const,
  data: {
    year: 2026,
    month: 10,
    budget: 100000,
    monthlyExpense: 10000,
    monthlyIncome: 20000,
    remainingBudget: 90000,
    familyMembers: 1,
  },
};
const foodBreakdown = {
  success: true as const,
  data: {
    year: 2026,
    month: 10,
    totalExpense: 10000,
    items: [{ categoryUuid: "food", name: "식비", icon: "🍚", totalAmount: 10000, percentage: 100 }],
  },
};
const emptyBreakdown = {
  success: true as const,
  data: { year: 2026, month: 10, totalExpense: 0, items: [] },
};
const dailyExpense = { success: true as const, data: [{ date: "2026-10-01", income: 0, expense: 10000 }] };

it("대시보드 합계 조회가 실패하면 예산 미설정으로 보이지 않고 나머지 구역은 그대로 보인다", async () => {
  jest.mocked(getMonthlyDailyStatsAction).mockResolvedValue(dailyExpense);
  jest.mocked(getMonthlyCategoryBreakdownAction).mockResolvedValue(foodBreakdown);

  render(await BudgetPage());

  expect(screen.getByText("예산과 이번 달 지출을 불러오지 못했어요")).toBeInTheDocument();
  expect(screen.queryByText("예산이 설정되지 않았습니다")).not.toBeInTheDocument();
  expect(screen.getByText(/오늘까지/)).toHaveTextContent("오늘까지 ₩10,000");
  expect(screen.getByText(/오늘까지/)).not.toHaveTextContent("%");
  expect(screen.getByText("식비")).toBeInTheDocument();
  expect(screen.queryByText(/예산의 \d+%/)).not.toBeInTheDocument();
});

it("예산이 실제로 0원이면 실패 문구 없이 예산 미설정을 보인다", async () => {
  jest.mocked(getDashboardStatsAction).mockResolvedValue({
    success: true,
    data: { ...octoberStats.data, budget: 0, monthlyExpense: 0, remainingBudget: 0 },
  });

  render(await BudgetPage());

  expect(screen.getByText("예산이 설정되지 않았습니다")).toBeInTheDocument();
  expect(screen.queryByText("예산과 이번 달 지출을 불러오지 못했어요")).not.toBeInTheDocument();
});

it("날짜별 지출 조회가 실패하면 누적 지출 0원 대신 실패를 보이고 예산은 그대로 보인다", async () => {
  jest.mocked(getDashboardStatsAction).mockResolvedValue(octoberStats);
  jest.mocked(getMonthlyDailyStatsAction).mockResolvedValue(failure);
  jest.mocked(getMonthlyCategoryBreakdownAction).mockResolvedValue(foodBreakdown);

  render(await BudgetPage());

  expect(screen.getByText("누적 지출을 불러오지 못했어요")).toBeInTheDocument();
  expect(screen.queryByText(/오늘까지/)).not.toBeInTheDocument();
  expect(screen.getByText("총 예산 ₩100,000")).toBeInTheDocument();
  expect(screen.getByText("30일 남음")).toBeInTheDocument();
  expect(screen.getByText("예산의 10%")).toBeInTheDocument();
});

it("카테고리 집계 조회가 실패하면 지출이 없다고 하지 않고 실패를 보인다", async () => {
  jest.mocked(getDashboardStatsAction).mockResolvedValue(octoberStats);

  render(await BudgetPage());

  expect(screen.getByText("카테고리별 지출을 불러오지 못했어요")).toBeInTheDocument();
  expect(screen.queryByText("이번 달 지출이 아직 없어요")).not.toBeInTheDocument();
});

it("날짜별 지출 조회만 실패하면 빈 카테고리 집계는 지출이 없다고 보인다", async () => {
  jest.mocked(getDashboardStatsAction).mockResolvedValue(octoberStats);
  jest.mocked(getMonthlyDailyStatsAction).mockResolvedValue(failure);
  jest.mocked(getMonthlyCategoryBreakdownAction).mockResolvedValue(emptyBreakdown);

  render(await BudgetPage());

  expect(screen.getByText("이번 달 지출이 아직 없어요")).toBeInTheDocument();
  expect(screen.queryByText("카테고리별 지출을 불러오지 못했어요")).not.toBeInTheDocument();
  expect(screen.getByText("누적 지출을 불러오지 못했어요")).toBeInTheDocument();
});

it("지출이 실제로 없는 달은 지출이 없다고 보인다", async () => {
  jest.mocked(getDashboardStatsAction).mockResolvedValue(octoberStats);
  jest.mocked(getMonthlyCategoryBreakdownAction).mockResolvedValue(emptyBreakdown);

  render(await BudgetPage());

  expect(screen.getByText("이번 달 지출이 아직 없어요")).toBeInTheDocument();
  expect(screen.getByText(/오늘까지/)).toHaveTextContent("오늘까지 ₩0 (0%)");
});

it("일별 통계의 인증 만료는 빈 차트로 숨기지 않고 로그인으로 보낸다", async () => {
  jest.mocked(getMonthlyDailyStatsAction).mockResolvedValue({
    success: false,
    error: { code: "A002", message: "만료" },
  });

  await expect(BudgetPage()).rejects.toThrow("redirect:/auth/signin?error=auth");
});

it("통계 인증 만료는 로그인으로 보낸다", async () => {
  jest.mocked(getDashboardStatsAction).mockResolvedValue({ success: false, error: { code: "A002", message: "만료" } });
  await expect(BudgetPage()).rejects.toThrow("redirect:/auth/signin?error=auth");
});

it("예산 항목 조회가 실패하면 항목 구역에만 실패 문구를 보이고 나머지는 그린다", async () => {
  jest.mocked(getBudgetItemsAction).mockResolvedValue({ success: false, error: { code: "C001", message: "조회 실패" } });

  render(await BudgetPage());

  expect(screen.getByText("예산 항목을 불러오지 못했어요")).toBeInTheDocument();
  expect(screen.getByText("2026년 10월")).toBeInTheDocument();
});

it("예산 항목과 지출 카테고리를 구역에 넘긴다", async () => {
  jest.mocked(getBudgetItemsAction).mockResolvedValue({
    success: true,
    data: [{ uuid: "00000000-0000-4000-8000-000000000101", name: "남편 용돈", monthlyLimit: 400000, categoryUuids: ["c1"], createdAt: "2026-10-01T00:00:00", updatedAt: "2026-10-01T00:00:00" }],
  });
  jest.mocked(getFamilyCategoriesAction).mockResolvedValue({
    success: true,
    data: [
      { uuid: "c1", familyUuid: "family", type: "EXPENSE", name: "식비", icon: null, createdAt: "", updatedAt: "" },
      { uuid: "c2", familyUuid: "family", type: "INCOME", name: "월급", icon: null, createdAt: "", updatedAt: "" },
    ],
  });

  render(await BudgetPage());

  expect(screen.getByText("남편 용돈")).toBeInTheDocument();
  expect(screen.getByText("식비")).toBeInTheDocument();
  expect(screen.queryByText("월급")).not.toBeInTheDocument();
});

it("예산 항목 조회의 인증 만료는 로그인으로 보낸다", async () => {
  jest.mocked(getBudgetItemsAction).mockResolvedValue({ success: false, error: { code: "A002", message: "만료" } });

  await expect(BudgetPage()).rejects.toThrow("redirect:/auth/signin?error=auth");
});
