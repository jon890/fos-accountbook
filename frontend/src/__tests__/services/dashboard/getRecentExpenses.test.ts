/** @jest-environment node */
jest.mock("@/lib/server/api/client", () => ({ serverApiGet: jest.fn() }));
jest.mock("@/lib/server/cache", () => ({
  getCachedDashboardStats: jest.fn(),
  getCachedFamilyCategories: jest.fn(),
}));

import { serverApiGet } from "@/lib/server/api/client";
import { getCachedFamilyCategories } from "@/lib/server/cache";
import { getRecentExpenses } from "@/services/dashboard/dashboard-service";
import { calendarExpense } from "@/test-fixtures/calendar";

describe("getRecentExpenses", () => {
  it("환급이 있는 지출은 실부담액을 돌려준다", async () => {
    jest.mocked(getCachedFamilyCategories).mockResolvedValue([]);
    jest.mocked(serverApiGet).mockResolvedValue({
      items: [calendarExpense({ amount: 69200, refundAmount: 49200 })],
      totalElements: 1,
      totalPages: 1,
      currentPage: 0,
    });

    expect((await getRecentExpenses("family-1"))[0].amount).toBe("20000");
  });
});
