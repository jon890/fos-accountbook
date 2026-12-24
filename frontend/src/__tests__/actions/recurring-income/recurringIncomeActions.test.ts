/**
 * 반복 수입 Server Action 테스트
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
jest.mock("@/services/recurring-income/recurring-income-service");
jest.mock("next/cache");

import {
  createRecurringIncomeAction,
  endRecurringIncomeAction,
  getRecurringIncomesAction,
  updateRecurringIncomeAction,
} from "@/actions/recurring-income";
import { getSelectedFamilyUuid, requireAuth } from "@/lib/server/auth/auth-helpers";
import {
  createRecurringIncome,
  endRecurringIncome,
  getRecurringIncomes,
  updateRecurringIncome,
} from "@/services/recurring-income/recurring-income-service";
import { revalidatePath } from "next/cache";
import { ErrorCode } from "@/lib/errors";
import type { RecurringIncome } from "@/types/recurring-income";

const mockRequireAuth = jest.mocked(requireAuth);
const mockFamily = jest.mocked(getSelectedFamilyUuid);
const mockCreate = jest.mocked(createRecurringIncome);
const mockUpdate = jest.mocked(updateRecurringIncome);
const mockEnd = jest.mocked(endRecurringIncome);
const mockGet = jest.mocked(getRecurringIncomes);
const mockRevalidate = jest.mocked(revalidatePath);

const UUID = "3f2b8c1e-6d4a-4b7e-9c2f-1a5d8e7b6c40";
const CATEGORY = "a1b2c3d4-e5f6-7890-abcd-ef1234567890";
const income: RecurringIncome = {
  uuid: UUID,
  name: "월급",
  amount: 3200000,
  categoryUuid: CATEGORY,
  category: null,
  schedule: { kind: "LAST_DAY", dayOfMonth: null },
  processedForMonth: false,
};
const input = {
  name: "월급",
  amount: 3200000,
  categoryUuid: CATEGORY,
  schedule: { kind: "DAY_OF_MONTH", dayOfMonth: 25 },
};

beforeEach(() => {
  jest.clearAllMocks();
  mockRequireAuth.mockResolvedValue(undefined as unknown as Awaited<ReturnType<typeof requireAuth>>);
  mockFamily.mockResolvedValue("family-1");
});

describe("createRecurringIncomeAction", () => {
  it("검증한 입력으로 선택 가족에 등록하고 화면을 다시 조회하게 한다", async () => {
    mockCreate.mockResolvedValue(income);

    const result = await createRecurringIncomeAction(input, "family-1");

    expect(result.success).toBe(true);
    expect(mockCreate).toHaveBeenCalledWith("family-1", input);
    expect(mockRevalidate).toHaveBeenCalledWith("/transactions");
    expect(mockRevalidate).toHaveBeenCalledWith("/analytics");
  });

  it("잘못된 일정은 API 를 부르지 않는다", async () => {
    const result = await createRecurringIncomeAction({
      ...input,
      schedule: { kind: "DAY_OF_MONTH", dayOfMonth: 32 },
    }, "family-1");

    expect(result.success).toBe(false);
    expect(mockCreate).not.toHaveBeenCalled();
  });

  it("미인증이면 실패하고 API 를 부르지 않는다", async () => {
    mockRequireAuth.mockRejectedValue(new Error("Unauthorized"));

    expect((await createRecurringIncomeAction(input, "family-1")).success).toBe(false);
    expect(mockCreate).not.toHaveBeenCalled();
  });

  it("가족을 고르지 않았으면 가족 미선택으로 실패한다", async () => {
    mockFamily.mockResolvedValue(null);

    const result = await createRecurringIncomeAction(input, "family-1");

    expect(result.success).toBe(false);
    expect(!result.success && result.error.code).toBe(ErrorCode.FAMILY_NOT_SELECTED);
    expect(mockCreate).not.toHaveBeenCalled();
  });
});

describe("updateRecurringIncomeAction", () => {
  it("보낸 필드만 넘긴다", async () => {
    mockUpdate.mockResolvedValue(income);

    const result = await updateRecurringIncomeAction(UUID, { amount: 3300000 }, "family-1");

    expect(result.success).toBe(true);
    expect(mockUpdate).toHaveBeenCalledWith("family-1", UUID, { amount: 3300000 });
    expect(mockRevalidate).toHaveBeenCalledWith("/transactions");
  });

  it("UUID 형식이 아니면 API 를 부르지 않는다", async () => {
    const result = await updateRecurringIncomeAction("../other", { amount: 1 }, "family-1");

    expect(result.success).toBe(false);
    expect(mockUpdate).not.toHaveBeenCalled();
  });
});

describe("endRecurringIncomeAction", () => {
  it("선택 가족의 설정을 종료한다", async () => {
    mockEnd.mockResolvedValue(undefined);

    expect((await endRecurringIncomeAction(UUID)).success).toBe(true);
    expect(mockEnd).toHaveBeenCalledWith("family-1", UUID);
  });

  it("UUID 형식이 아니면 API 를 부르지 않는다", async () => {
    expect((await endRecurringIncomeAction("not-a-uuid")).success).toBe(false);
    expect(mockEnd).not.toHaveBeenCalled();
  });
});

describe("getRecurringIncomesAction", () => {
  it("조회 월을 넘긴다", async () => {
    mockGet.mockResolvedValue({ items: [income] });

    const result = await getRecurringIncomesAction("2026-04");

    expect(result.success).toBe(true);
    expect(mockGet).toHaveBeenCalledWith("family-1", "2026-04");
  });

  it("조회 월이 없으면 백엔드 기본값을 쓴다", async () => {
    mockGet.mockResolvedValue({ items: [] });

    await getRecurringIncomesAction();

    expect(mockGet).toHaveBeenCalledWith("family-1", undefined);
  });

  it("YYYY-MM 이 아닌 월은 API 를 부르지 않는다", async () => {
    expect((await getRecurringIncomesAction("2026-13")).success).toBe(false);
    expect(mockGet).not.toHaveBeenCalled();
  });
});
