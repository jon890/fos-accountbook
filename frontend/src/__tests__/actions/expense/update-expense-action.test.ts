/**
 * Update Expense Action 테스트
 * @jest-environment node
 *
 * 테스트 범위:
 * - Zod 검증
 * - 성공/실패 플로우
 * - API 통신 모킹
 * - 에러 처리
 * - familyUuid 소유권 검증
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

import { updateExpenseAction } from "@/actions/expense/update-expense-action";
import { requireAuth, getSelectedFamilyUuid } from "@/lib/server/auth/auth-helpers";
import { revalidatePath } from "next/cache";
import type { Session } from "next-auth";
import { updateExpense } from "@/services/expense/expense-service";
import { ServerApiError } from "@/lib/server/api/types";

const mockRequireAuth = requireAuth as jest.MockedFunction<typeof requireAuth>;
const mockGetSelectedFamilyUuid = getSelectedFamilyUuid as jest.MockedFunction<
  typeof getSelectedFamilyUuid
>;
const mockedRevalidatePath = revalidatePath as jest.MockedFunction<
  typeof revalidatePath
>;
const mockUpdateExpense = updateExpense as jest.MockedFunction<typeof updateExpense>;

const mockSession: Session = {
  user: { userUuid: "user-1" },
  expires: new Date(Date.now() + 24 * 60 * 60 * 1000).toISOString(),
};

describe("updateExpenseAction", () => {
  beforeEach(() => {
    jest.clearAllMocks();
    mockRequireAuth.mockResolvedValue(mockSession);
    mockGetSelectedFamilyUuid.mockResolvedValue("family-uuid");
    mockUpdateExpense.mockResolvedValue(undefined);
  });

  const createFormData = (data: Record<string, string>) => {
    const formData = new FormData();
    Object.entries(data).forEach(([key, value]) => {
      formData.append(key, value);
    });
    return formData;
  };

  it("유효한 데이터로 지출 수정에 성공한다", async () => {
    // Given
    const formData = createFormData({
      expenseUuid: "test-uuid",
      familyUuid: "family-uuid",
      amount: "50000",
      categoryId: "category-uuid",
      description: "수정된 설명",
      date: "2025-01-15",
    });

    const initialState = { success: false, message: "", errors: {} };

    // When
    const result = await updateExpenseAction(initialState, formData);

    // Then
    expect(result.success).toBe(true);
    expect(result.message).toBe("지출이 수정되었습니다");
    expect(mockUpdateExpense).toHaveBeenCalledWith(
      "family-uuid",
      "test-uuid",
      expect.objectContaining({ amount: 50000 }),
    );
    expect(mockedRevalidatePath).toHaveBeenCalledWith("/transactions");
    expect(mockedRevalidatePath).toHaveBeenCalledWith("/calendar");
    expect(mockedRevalidatePath).toHaveBeenCalledWith("/budget");
    expect(mockedRevalidatePath).not.toHaveBeenCalledWith("/");
    expect(mockedRevalidatePath).toHaveBeenCalledWith("/analytics");
  });

  it("필수 필드(expenseUuid)가 없으면 에러를 반환한다", async () => {
    // Given
    const formData = createFormData({
      familyUuid: "family-uuid",
      amount: "50000",
    });

    const initialState = { success: false, message: "", errors: {} };

    // When
    const result = await updateExpenseAction(initialState, formData);

    // Then
    expect(result.success).toBe(false);
    expect(result.errors).toBeDefined();
  });

  it("금액이 0보다 작으면 에러를 반환한다", async () => {
    // Given
    const formData = createFormData({
      expenseUuid: "test-uuid",
      familyUuid: "family-uuid",
      amount: "-1000",
    });

    const initialState = { success: false, message: "", errors: {} };

    // When
    const result = await updateExpenseAction(initialState, formData);

    // Then
    expect(result.success).toBe(false);
    expect(result.errors?.amount).toBeDefined();
  });

  it("금액만 수정해도 성공한다", async () => {
    const formData = createFormData({
      expenseUuid: "test-uuid",
      familyUuid: "family-uuid",
      amount: "30000",
    });

    const initialState = { success: false, message: "", errors: {} };

    // When
    const result = await updateExpenseAction(initialState, formData);

    // Then
    expect(result.success).toBe(true);
  });

  it("API 호출 실패 시 에러 메시지를 반환한다", async () => {
    // Given
    mockUpdateExpense.mockRejectedValueOnce(new Error("Network error"));

    const formData = createFormData({
      expenseUuid: "test-uuid",
      familyUuid: "family-uuid",
      amount: "50000",
    });

    const initialState = { success: false, message: "", errors: {} };

    // When
    const result = await updateExpenseAction(initialState, formData);

    // Then
    expect(result.success).toBe(false);
    expect(result.message).toContain("오류");
  });

  it("날짜 형식을 ISO 8601로 변환한다", async () => {
    // Given
    const formData = createFormData({
      expenseUuid: "test-uuid",
      familyUuid: "family-uuid",
      amount: "50000",
      date: "2025-01-15",
    });

    const initialState = { success: false, message: "", errors: {} };

    // When
    await updateExpenseAction(initialState, formData);

    // Then
    const callArg = mockUpdateExpense.mock.calls[0][2];
    expect(callArg?.date).toBe("2025-01-15");
  });

  it("아무것도 수정하지 않으면 에러를 반환한다", async () => {
    // Given
    const formData = createFormData({
      expenseUuid: "test-uuid",
      familyUuid: "family-uuid",
    });

    const initialState = { success: false, message: "", errors: {} };

    // When
    const result = await updateExpenseAction(initialState, formData);

    // Then
    expect(result.success).toBe(false);
    expect(result.message).toBe("수정할 내용이 없습니다");
  });

  it("familyUuid가 세션과 다르면 권한 에러를 반환한다", async () => {
    // Given
    const formData = createFormData({
      expenseUuid: "test-uuid",
      familyUuid: "attacker-family-uuid",
      amount: "50000",
    });

    const initialState = { success: false, message: "", errors: {} };

    // When
    const result = await updateExpenseAction(initialState, formData);

    // Then
    expect(result.success).toBe(false);
    expect(result.message).toContain("다른 곳에서 가족을 바꿔 저장하지 않았습니다");
    expect(result.errorCode).toBe("F003");
  });

  it("세션에 가족 정보가 없으면 에러를 반환한다", async () => {
    // Given
    mockGetSelectedFamilyUuid.mockResolvedValueOnce(null);

    const formData = createFormData({
      expenseUuid: "test-uuid",
      familyUuid: "family-uuid",
      amount: "50000",
    });

    const initialState = { success: false, message: "", errors: {} };

    // When
    const result = await updateExpenseAction(initialState, formData);

    // Then
    expect(result.success).toBe(false);
    expect(result.message).toBe("가족이 선택되지 않았습니다. 먼저 가족을 선택해주세요.");
    expect(result.errorCode).toBe("F002");
  });

  it.each([true, false])("excludeFromBudget=%s만 수정해도 서비스 요청에 전달한다", async (excludeFromBudget) => {
    const formData = createFormData({
      expenseUuid: "test-uuid",
      familyUuid: "family-uuid",
      excludeFromBudget: String(excludeFromBudget),
    });

    const result = await updateExpenseAction({ success: false, message: "", errors: {} }, formData);

    expect(result.success).toBe(true);
    expect(mockUpdateExpense).toHaveBeenCalledWith(
      "family-uuid",
      "test-uuid",
      expect.objectContaining({ excludeFromBudget }),
    );
  });

  it("excludeFromBudget가 없으면 서비스 요청 객체에 넣지 않는다", async () => {
    const formData = createFormData({
      expenseUuid: "test-uuid",
      familyUuid: "family-uuid",
      amount: "30000",
    });

    await updateExpenseAction({ success: false, message: "", errors: {} }, formData);

    expect(mockUpdateExpense.mock.calls[0][2]).not.toHaveProperty("excludeFromBudget");
  });

  const initialState = { success: false, message: "", errors: {} };

  it.each([
    ["환급액과 날짜", { refundAmount: "49200", refundedOn: "2026-12-05" }, { refundAmount: 49200, refundedOn: "2026-12-05" }],
    ["환급을 지우는 0원", { refundAmount: "0" }, { refundAmount: 0 }],
  ])("%s만 보내도 수정으로 보고 서비스에 전달한다", async (_, fields, expected) => {
    const result = await updateExpenseAction(
      initialState,
      createFormData({ expenseUuid: "test-uuid", familyUuid: "family-uuid", ...fields }),
    );

    expect(result.success).toBe(true);
    expect(mockUpdateExpense).toHaveBeenCalledWith("family-uuid", "test-uuid", expected);
  });

  it("환급 값이 없으면 서비스 요청 객체에 넣지 않는다", async () => {
    await updateExpenseAction(
      initialState,
      createFormData({ expenseUuid: "test-uuid", familyUuid: "family-uuid", amount: "30000" }),
    );

    expect(mockUpdateExpense.mock.calls[0][2]).not.toHaveProperty("refundAmount");
    expect(mockUpdateExpense.mock.calls[0][2]).not.toHaveProperty("refundedOn");
  });

  it.each([
    ["음수 환급액", { refundAmount: "-1" }, "refundAmount"],
    ["숫자가 아닌 환급액", { refundAmount: "abc" }, "refundAmount"],
    ["날짜가 아닌 환급받은 날짜", { refundAmount: "1000", refundedOn: "2026-13-40" }, "refundedOn"],
  ] as const)("%s은 저장하지 않고 그 칸의 오류를 돌려준다", async (_, fields, field) => {
    const result = await updateExpenseAction(
      initialState,
      createFormData({ expenseUuid: "test-uuid", familyUuid: "family-uuid", ...fields }),
    );

    expect(result.success).toBe(false);
    expect(result.errors?.[field]).toHaveLength(1);
    expect(mockUpdateExpense).not.toHaveBeenCalled();
  });

  it("창을 연 사이 늘어난 환급액보다 결제 금액이 작아 백엔드가 거절하면 그 이유를 보인다", async () => {
    mockUpdateExpense.mockRejectedValueOnce(
      new ServerApiError("환급액은 결제 금액보다 클 수 없습니다", 400, { code: "E005" }),
    );

    const result = await updateExpenseAction(
      initialState,
      createFormData({ expenseUuid: "test-uuid", familyUuid: "family-uuid", amount: "40000" }),
    );

    expect(result).toEqual({
      success: false,
      message: "환급액은 결제 금액보다 클 수 없습니다",
      errors: {},
    });
  });

  const cardUuid = "99999999-9999-4999-8999-000000000001";

  it.each([
    ["다른 결제수단", { paymentMethodUuid: cardUuid }, { paymentMethodUuid: cardUuid }],
    ["비우기", { clearPaymentMethod: "true" }, { clearPaymentMethod: true }],
  ])("결제수단만 바꿔도(%s) 수정으로 보고 그 값만 전달한다", async (_, fields, expected) => {
    const result = await updateExpenseAction(
      initialState,
      createFormData({ expenseUuid: "test-uuid", familyUuid: "family-uuid", ...fields }),
    );

    expect(result.success).toBe(true);
    expect(mockUpdateExpense).toHaveBeenCalledWith("family-uuid", "test-uuid", expected);
  });

  it("메모만 고치면 결제수단을 서비스 요청 객체에 넣지 않는다", async () => {
    await updateExpenseAction(
      initialState,
      createFormData({ expenseUuid: "test-uuid", familyUuid: "family-uuid", description: "병원" }),
    );

    expect(mockUpdateExpense.mock.calls[0][2]).not.toHaveProperty("paymentMethodUuid");
    expect(mockUpdateExpense.mock.calls[0][2]).not.toHaveProperty("clearPaymentMethod");
  });

  it("창을 연 사이 새로 고른 결제수단이 삭제됐으면 다시 고르라고 알린다", async () => {
    mockUpdateExpense.mockRejectedValueOnce(
      new ServerApiError("결제수단을 찾을 수 없습니다", 404, { code: "PM001", message: "결제수단을 찾을 수 없습니다" }),
    );

    const result = await updateExpenseAction(
      initialState,
      createFormData({ expenseUuid: "test-uuid", familyUuid: "family-uuid", paymentMethodUuid: cardUuid }),
    );

    expect(result.message).toBe("고른 결제수단이 삭제됐어요. 다른 결제수단을 골라 주세요");
    expect(result.errors?.paymentMethodUuid).toHaveLength(1);
  });
});
