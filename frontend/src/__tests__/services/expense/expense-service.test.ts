jest.mock("@/lib/server/api/client", () => ({
  serverApiDelete: jest.fn(),
  serverApiGet: jest.fn(),
  serverApiPost: jest.fn(),
  serverApiPut: jest.fn(),
}));

import { createExpense, getExpenses, updateExpense } from "@/services/expense/expense-service";
import { serverApiGet, serverApiPost, serverApiPut } from "@/lib/server/api/client";
import { getExpensesResponseSchema } from "@/lib/schemas/responses/transaction";

const mockServerApiPost = serverApiPost as jest.MockedFunction<typeof serverApiPost>;
const mockServerApiPut = serverApiPut as jest.MockedFunction<typeof serverApiPut>;
const mockServerApiGet = serverApiGet as jest.MockedFunction<typeof serverApiGet>;

describe("expense-service", () => {
  beforeEach(() => {
    jest.clearAllMocks();
    mockServerApiPost.mockResolvedValue(undefined);
    mockServerApiPut.mockResolvedValue(undefined);
  });

  it.each([true, false])("생성 요청에 excludeFromBudget=%s를 유지한다", async (excludeFromBudget) => {
    await createExpense("family-1", {
      amount: 1000,
      categoryId: "category-1",
      date: "2026-10-01",
      excludeFromBudget,
    });

    expect(mockServerApiPost).toHaveBeenCalledWith(
      "/families/family-1/expenses",
      expect.objectContaining({ excludeFromBudget }),
    );
  });

  it("누락한 생성 플래그는 요청 객체에 넣지 않는다", async () => {
    await createExpense("family-1", { amount: 1000, categoryId: "category-1", date: "2026-10-01" });
    expect(mockServerApiPost.mock.calls[0][1]).not.toHaveProperty("excludeFromBudget");
  });

  it("한국 시간 새벽에 날짜 없이 등록하면 전날로 저장될 UTC 시각을 보내지 않는다", async () => {
    // 한국 시간 2026-10-01 05:00. 백엔드는 날짜가 없으면 한국 시간의 지금을 쓴다
    jest.useFakeTimers({ now: new Date("2026-09-30T20:00:00Z") });
    try {
      await createExpense("family-1", { amount: 1000, categoryId: "category-1" });
    } finally {
      jest.useRealTimers();
    }
    expect(mockServerApiPost.mock.calls[0][1]).not.toHaveProperty("date");
  });

  it("고른 날짜는 그 날짜 그대로 보낸다", async () => {
    await createExpense("family-1", { amount: 1000, categoryId: "category-1", date: "2026-10-01" });
    expect(mockServerApiPost.mock.calls[0][1]).toHaveProperty("date", "2026-10-01T00:00:00.000Z");
  });

  it.each([true, false])("수정 요청에 excludeFromBudget=%s를 유지한다", async (excludeFromBudget) => {
    await updateExpense("family-1", "expense-1", { excludeFromBudget });
    expect(mockServerApiPut).toHaveBeenCalledWith(
      "/families/family-1/expenses/expense-1",
      { excludeFromBudget },
    );
  });

  it("누락한 수정 플래그는 요청 객체에 넣지 않는다", async () => {
    await updateExpense("family-1", "expense-1", {});
    expect(mockServerApiPut).toHaveBeenCalledWith("/families/family-1/expenses/expense-1", {});
  });

  it("목록 조회에 지출 목록 응답 스키마를 넘긴다", async () => {
    const page = { items: [], totalElements: 0, totalPages: 0, currentPage: 0 };
    mockServerApiGet.mockResolvedValue(page);

    await expect(getExpenses("family-1", { page: 2, limit: 10 })).resolves.toBe(page);
    expect(mockServerApiGet).toHaveBeenCalledWith(
      "/families/family-1/expenses?page=1&size=10",
      expect.objectContaining({ schema: getExpensesResponseSchema }),
    );
  });

  it("등록 요청에 환급액과 환급받은 날짜를 시각 없이 그대로 보낸다", async () => {
    await createExpense("family-1", {
      amount: 69200,
      categoryId: "category-1",
      refundAmount: 49200,
      refundedOn: "2026-12-05",
    });

    expect(mockServerApiPost.mock.calls[0][1]).toEqual(
      expect.objectContaining({ amount: 69200, refundAmount: 49200, refundedOn: "2026-12-05" }),
    );
  });

  it("환급을 적지 않은 등록은 환급 필드를 보내지 않는다", async () => {
    await createExpense("family-1", { amount: 1000, categoryId: "category-1" });

    expect(mockServerApiPost.mock.calls[0][1]).not.toHaveProperty("refundAmount");
    expect(mockServerApiPost.mock.calls[0][1]).not.toHaveProperty("refundedOn");
  });

  it("환급만 고치면 결제 금액과 결제한 날짜를 보내지 않는다", async () => {
    await updateExpense("family-1", "expense-1", { refundAmount: 49200, refundedOn: "2026-12-05" });

    expect(mockServerApiPut).toHaveBeenCalledWith("/families/family-1/expenses/expense-1", {
      refundAmount: 49200,
      refundedOn: "2026-12-05",
    });
  });

  it("환급을 지우는 0원을 빠뜨리지 않고 보낸다", async () => {
    await updateExpense("family-1", "expense-1", { refundAmount: 0 });

    expect(mockServerApiPut).toHaveBeenCalledWith("/families/family-1/expenses/expense-1", { refundAmount: 0 });
  });

  it("결제수단은 고른 것과 비우기만 보내고, 바꾸지 않으면 보내지 않는다", async () => {
    await createExpense("family-1", { amount: 1000, categoryId: "category-1", paymentMethodUuid: "card" });
    await createExpense("family-1", { amount: 1000, categoryId: "category-1" });
    expect(mockServerApiPost.mock.calls[0][1]).toHaveProperty("paymentMethodUuid", "card");
    expect(mockServerApiPost.mock.calls[1][1]).not.toHaveProperty("paymentMethodUuid");

    await updateExpense("family-1", "expense-1", { paymentMethodUuid: "card" });
    await updateExpense("family-1", "expense-1", { clearPaymentMethod: true });
    await updateExpense("family-1", "expense-1", { description: "병원" });
    expect(mockServerApiPut.mock.calls.map(([, body]) => body)).toEqual([
      { paymentMethodUuid: "card" },
      { clearPaymentMethod: true },
      { description: "병원" },
    ]);
  });

  it("결제수단으로 거르면 목록 조회에 paymentMethodId 를 붙인다", async () => {
    await getExpenses("family-1", { paymentMethodId: "card" });
    expect(mockServerApiGet).toHaveBeenCalledWith(
      "/families/family-1/expenses?page=0&size=25&paymentMethodId=card",
      expect.anything(),
    );
  });
});
