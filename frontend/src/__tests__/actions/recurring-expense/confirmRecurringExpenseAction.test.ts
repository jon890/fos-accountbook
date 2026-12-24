/**
 * confirmRecurringExpenseAction 테스트
 * @jest-environment node
 */

jest.mock("@/lib/env/server.env", () => ({
  serverEnv: { BACKEND_API_URL: "http://localhost:8080" },
}));
jest.mock("@/lib/server/auth/auth", () => ({
  handlers: {},
  auth: jest.fn(),
  signIn: jest.fn(),
  signOut: jest.fn(),
}));
jest.mock("@/lib/server/auth/auth-helpers");
jest.mock("@/services/recurring-expense/recurring-expense-service");
jest.mock("next/cache");

import { confirmRecurringExpenseAction } from "@/actions/recurring-expense";
import { ServerApiError } from "@/lib/server/api/types";
import { getSelectedFamilyUuid } from "@/lib/server/auth/auth-helpers";
import { confirmRecurringExpense } from "@/services/recurring-expense/recurring-expense-service";
import { revalidatePath } from "next/cache";

const mockConfirm = jest.mocked(confirmRecurringExpense);

const UUID = "3f2b8c1e-6d4a-4b7e-9c2f-1a5d8e7b6c40";
const confirmation = { yearMonth: "2027-01", amount: 155610, date: "2026-12-27" };

describe("confirmRecurringExpenseAction", () => {
  beforeEach(() => {
    jest.clearAllMocks();
    jest.mocked(getSelectedFamilyUuid).mockResolvedValue("family-1");
  });

  it("고친 금액과 날짜를 납부 달과 함께 보내고 거래를 보이는 화면을 모두 새로 읽는다", async () => {
    mockConfirm.mockResolvedValue(undefined);

    const result = await confirmRecurringExpenseAction(UUID, confirmation, "family-1");

    expect(result.success).toBe(true);
    expect(mockConfirm).toHaveBeenCalledWith("family-1", UUID, confirmation);
    expect(jest.mocked(revalidatePath).mock.calls.flat()).toEqual([
      "/calendar",
      "/transactions",
      "/analytics",
      "/budget",
    ]);
  });

  it.each([
    ["UUID 가 아닌 항목", "../other", confirmation],
    ["0원", UUID, { ...confirmation, amount: 0 }],
    ["없는 날짜", UUID, { ...confirmation, date: "2027-02-30" }],
    ["형식이 틀린 달", UUID, { ...confirmation, yearMonth: "2027-1" }],
  ])("%s 은 백엔드에 보내지 않는다", async (_name, uuid, data) => {
    const result = await confirmRecurringExpenseAction(uuid, data, "family-1");

    expect(result).toMatchObject({ success: false, error: { code: "C001" } });
    expect(mockConfirm).not.toHaveBeenCalled();
  });

  it.each([
    [409, "RE003", "이미 기록한 항목이에요"],
    [404, "RE001", "종료했거나 없는 고정지출이에요"],
    [400, "RE004", "지금은 확인해서 기록할 수 없는 항목이에요"],
  ])("백엔드가 %i %s 로 거절하면 코드와 화면 문구를 돌려준다", async (status, code, message) => {
    mockConfirm.mockRejectedValue(new ServerApiError("거절", status, { code, message: "백엔드 문구" }));

    const result = await confirmRecurringExpenseAction(UUID, confirmation, "family-1");

    expect(result).toMatchObject({ success: false, error: { code, message } });
    expect(revalidatePath).not.toHaveBeenCalled();
  });

  it("날짜 범위를 벗어나면 백엔드 문구를 그대로 돌려준다", async () => {
    mockConfirm.mockRejectedValue(
      new ServerApiError("거절", 400, { code: "E003", message: "올바르지 않은 지출 날짜입니다" }),
    );

    const result = await confirmRecurringExpenseAction(UUID, confirmation, "family-1");

    expect(result).toMatchObject({
      success: false,
      error: { code: "C001", message: "올바르지 않은 지출 날짜입니다" },
    });
  });
});
