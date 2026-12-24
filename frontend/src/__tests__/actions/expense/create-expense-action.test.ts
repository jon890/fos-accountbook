/**
 * createExpenseAction 테스트
 * @jest-environment node
 */

jest.mock("@/lib/env/server.env", () => ({
  serverEnv: {
    BACKEND_API_URL: "http://localhost:8080",
  },
}));
jest.mock("@/lib/server/auth/auth", () => ({
  handlers: {},
  auth: jest.fn(),
  signIn: jest.fn(),
  signOut: jest.fn(),
}));
jest.mock("@/lib/server/auth/auth-helpers");
jest.mock("@/lib/server/api/client");
jest.mock("@/services/expense/expense-service");
jest.mock("next/cache");

import { createExpenseAction } from "@/actions/expense/create-expense-action";
import { serverApiClient } from "@/lib/server/api/client";
import {
  requireAuth,
  getSelectedFamilyUuid,
} from "@/lib/server/auth/auth-helpers";
import { revalidatePath } from "next/cache";
import { ServerApiError } from "@/lib/server/api/types";
import { createExpense } from "@/services/expense/expense-service";

const mockRequireAuth = requireAuth as jest.MockedFunction<
  typeof requireAuth
>;
const mockGetSelectedFamilyUuid = getSelectedFamilyUuid as jest.MockedFunction<
  typeof getSelectedFamilyUuid
>;
const mockServerApiClient = serverApiClient as jest.MockedFunction<
  typeof serverApiClient
>;
const mockRevalidatePath = revalidatePath as jest.MockedFunction<
  typeof revalidatePath
>;
const mockCreateExpense = createExpense as jest.MockedFunction<typeof createExpense>;

describe("createExpenseAction", () => {
  beforeEach(() => {
    jest.clearAllMocks();
    mockRequireAuth.mockResolvedValue(undefined as never);
    mockCreateExpense.mockResolvedValue(undefined);
  });

  it("지출 생성 성공 시 /transactions, /, /analytics를 revalidate한다", async () => {
    // Given
    mockGetSelectedFamilyUuid.mockResolvedValue("family-1");
    mockServerApiClient.mockResolvedValue({ data: { uuid: "expense-1" } });

    const formData = new FormData();
    formData.append("familyUuid", "family-1");
    formData.append("amount", "10000");
    formData.append("categoryId", "category-1");
    formData.append("date", "2025-01-15");

    const initialState = { success: false, message: "", errors: {} };

    // When
    const result = await createExpenseAction(initialState, formData);

    // Then
    expect(result.success).toBe(true);
    expect(mockRevalidatePath).toHaveBeenCalledWith("/transactions");
    expect(mockRevalidatePath).toHaveBeenCalledWith("/calendar");
    expect(mockRevalidatePath).toHaveBeenCalledWith("/budget");
    expect(mockRevalidatePath).not.toHaveBeenCalledWith("/");
    expect(mockRevalidatePath).toHaveBeenCalledWith("/analytics");
  });

  it.each([true, false])("excludeFromBudget=%s를 서비스 요청에 전달한다", async (excludeFromBudget) => {
    mockGetSelectedFamilyUuid.mockResolvedValue("family-1");
    const formData = new FormData();
    formData.append("familyUuid", "family-1");
    formData.append("amount", "10000");
    formData.append("categoryId", "category-1");
    formData.append("excludeFromBudget", String(excludeFromBudget));

    await createExpenseAction({ success: false, message: "", errors: {} }, formData);

    expect(mockCreateExpense).toHaveBeenCalledWith(
      "family-1",
      expect.objectContaining({ excludeFromBudget }),
    );
  });

  it("excludeFromBudget가 없으면 서비스 요청 객체에 넣지 않는다", async () => {
    mockGetSelectedFamilyUuid.mockResolvedValue("family-1");
    const formData = new FormData();
    formData.append("familyUuid", "family-1");
    formData.append("amount", "10000");
    formData.append("categoryId", "category-1");

    await createExpenseAction({ success: false, message: "", errors: {} }, formData);

    expect(mockCreateExpense.mock.calls[0][1]).not.toHaveProperty("excludeFromBudget");
  });

  it("환급액과 날짜를 서비스 요청에 전달하고, 없으면 넣지 않는다", async () => {
    mockGetSelectedFamilyUuid.mockResolvedValue("family-1");
    const formData = new FormData();
    formData.append("familyUuid", "family-1");
    formData.append("amount", "69200");
    formData.append("categoryId", "category-1");
    await createExpenseAction({ success: false, message: "", errors: {} }, formData);
    formData.append("refundAmount", "49200");
    formData.append("refundedOn", "2026-12-05");
    await createExpenseAction({ success: false, message: "", errors: {} }, formData);

    expect(mockCreateExpense.mock.calls[0][1]).not.toHaveProperty("refundAmount");
    expect(mockCreateExpense.mock.calls[0][1]).not.toHaveProperty("refundedOn");
    expect(mockCreateExpense.mock.calls[1][1]).toEqual(
      expect.objectContaining({ amount: 69200, refundAmount: 49200, refundedOn: "2026-12-05" }),
    );
  });

  describe("결제수단", () => {
    const cardUuid = "99999999-9999-4999-8999-000000000001";
    const initialState = { success: false, message: "", errors: {} };

    function expenseForm(paymentMethodUuid?: string) {
      const formData = new FormData();
      formData.append("familyUuid", "family-1");
      formData.append("amount", "5000");
      formData.append("categoryId", "category-1");
      if (paymentMethodUuid !== undefined) formData.append("paymentMethodUuid", paymentMethodUuid);
      return formData;
    }

    beforeEach(() => mockGetSelectedFamilyUuid.mockResolvedValue("family-1"));

    it("고른 결제수단을 전달하고, 고르지 않으면 넣지 않고 저장한다", async () => {
      await createExpenseAction(initialState, expenseForm(cardUuid));
      expect((await createExpenseAction(initialState, expenseForm())).success).toBe(true);

      expect(mockCreateExpense.mock.calls[0][1]).toHaveProperty("paymentMethodUuid", cardUuid);
      expect(mockCreateExpense.mock.calls[1][1]).not.toHaveProperty("paymentMethodUuid");
    });

    it("UUID 형식이 아닌 결제수단은 저장하지 않고 그 칸의 오류를 돌려준다", async () => {
      const result = await createExpenseAction(initialState, expenseForm("card"));

      expect(result.errors?.paymentMethodUuid).toHaveLength(1);
      expect(mockCreateExpense).not.toHaveBeenCalled();
    });

    it("창을 연 사이 고른 결제수단이 삭제됐으면 다시 고르라고 알린다", async () => {
      mockCreateExpense.mockRejectedValueOnce(
        new ServerApiError("결제수단을 찾을 수 없습니다", 404, { code: "PM001", message: "결제수단을 찾을 수 없습니다" }),
      );

      const result = await createExpenseAction(initialState, expenseForm(cardUuid));

      expect(result.success).toBe(false);
      expect(result.message).toBe("고른 결제수단이 삭제됐어요. 다른 결제수단을 골라 주세요");
      expect(result.errors?.paymentMethodUuid).toHaveLength(1);
    });
  });
});
