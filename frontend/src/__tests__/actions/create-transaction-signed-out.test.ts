/**
 * 로그인이 풀린 상태에서 거래를 등록할 때의 결과 테스트
 * @jest-environment node
 */

jest.mock("@/lib/server/cache", () => ({ getCachedSession: jest.fn() }));
jest.mock("@/services/family/family-service", () => ({ getFamilies: jest.fn() }));
jest.mock("@/services/expense/expense-service", () => ({ createExpense: jest.fn() }));
jest.mock("@/services/income/income-service", () => ({ createIncome: jest.fn() }));
jest.mock("next/cache", () => ({ revalidatePath: jest.fn() }));
jest.mock("next/navigation", () => ({
  redirect: jest.fn(() => {
    throw new Error("NEXT_REDIRECT");
  }),
}));

import { createExpenseAction } from "@/actions/expense/create-expense-action";
import { createIncomeAction } from "@/actions/income/create-income-action";
import { getCachedSession } from "@/lib/server/cache";
import { createExpense } from "@/services/expense/expense-service";
import { createIncome } from "@/services/income/income-service";

const initialState = { message: "", errors: {}, success: false };

function transactionForm() {
  const formData = new FormData();
  formData.append("amount", "10000");
  formData.append("categoryId", "category-1");
  formData.append("date", "2026-10-10");
  return formData;
}

describe("로그인이 풀린 상태의 거래 등록", () => {
  beforeEach(() => {
    jest.clearAllMocks();
    jest.mocked(getCachedSession).mockResolvedValue(null);
  });

  it("지출 등록은 내부 오류 문구 대신 로그인이 필요하다고 알린다", async () => {
    const result = await createExpenseAction(initialState, transactionForm());

    expect(result).toEqual({ success: false, message: "로그인이 필요합니다", errorCode: "A001" });
    expect(createExpense).not.toHaveBeenCalled();
  });

  it("수입 등록은 내부 오류 문구 대신 로그인이 필요하다고 알린다", async () => {
    const result = await createIncomeAction(initialState, transactionForm());

    expect(result).toEqual({ success: false, message: "로그인이 필요합니다", errorCode: "A001" });
    expect(createIncome).not.toHaveBeenCalled();
  });
});
