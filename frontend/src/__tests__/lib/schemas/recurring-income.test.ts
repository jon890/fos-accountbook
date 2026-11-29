import {
  recurringIncomeSchema,
  updateRecurringIncomeSchema,
} from "@/lib/schemas/recurring-income";
import { recurringIncomeResponseSchema } from "@/lib/schemas/responses/recurring-income";

const CATEGORY = "a1b2c3d4-e5f6-7890-abcd-ef1234567890";
const base = { name: "월급", amount: 3200000, categoryUuid: CATEGORY };

describe("반복 수입 입력 스키마", () => {
  it("1~31일과 말일을 받는다", () => {
    expect(recurringIncomeSchema.safeParse({ ...base, schedule: { kind: "DAY_OF_MONTH", dayOfMonth: 31 } }).success).toBe(true);
    expect(recurringIncomeSchema.safeParse({ ...base, schedule: { kind: "DAY_OF_MONTH", dayOfMonth: 1 } }).success).toBe(true);
    expect(recurringIncomeSchema.safeParse({ ...base, schedule: { kind: "LAST_DAY" } }).success).toBe(true);
  });

  it.each([0, 32, 1.5])("일자 %s 는 거절한다", (dayOfMonth) => {
    const result = recurringIncomeSchema.safeParse({
      ...base,
      schedule: { kind: "DAY_OF_MONTH", dayOfMonth },
    });
    expect(result.success).toBe(false);
  });

  it("일자 지정에 일자가 없거나 말일에 일자가 있으면 거절한다", () => {
    expect(recurringIncomeSchema.safeParse({ ...base, schedule: { kind: "DAY_OF_MONTH" } }).success).toBe(false);
    expect(
      recurringIncomeSchema.safeParse({ ...base, schedule: { kind: "LAST_DAY", dayOfMonth: 25 } }).success,
    ).toBe(false);
  });

  it("이름·금액·카테고리를 확인한다", () => {
    const schedule = { kind: "LAST_DAY" };
    expect(recurringIncomeSchema.safeParse({ ...base, name: " ", schedule }).success).toBe(false);
    expect(recurringIncomeSchema.safeParse({ ...base, amount: 0, schedule }).success).toBe(false);
    expect(recurringIncomeSchema.safeParse({ ...base, categoryUuid: "x", schedule }).success).toBe(false);
  });

  it("수정은 보낸 필드만 검사한다", () => {
    expect(updateRecurringIncomeSchema.safeParse({ amount: 1000 }).success).toBe(true);
    expect(updateRecurringIncomeSchema.safeParse({ schedule: { kind: "DAY_OF_MONTH", dayOfMonth: 40 } }).success).toBe(false);
  });
});

describe("반복 수입 응답 스키마", () => {
  const response = {
    uuid: "11111111-1111-1111-1111-111111111111",
    name: "월급",
    amount: 3200000,
    categoryUuid: CATEGORY,
    category: { uuid: CATEGORY, name: "급여", color: "#22c55e", icon: "💰", type: "INCOME" },
    processedForMonth: false,
  };

  it("말일 일정의 dayOfMonth null 을 받는다", () => {
    expect(
      recurringIncomeResponseSchema.safeParse({ ...response, schedule: { kind: "LAST_DAY", dayOfMonth: null } })
        .success,
    ).toBe(true);
  });

  it("일자 지정 일정과 카테고리 null 을 받는다", () => {
    expect(
      recurringIncomeResponseSchema.safeParse({
        ...response,
        category: null,
        schedule: { kind: "DAY_OF_MONTH", dayOfMonth: 25 },
      }).success,
    ).toBe(true);
  });
});
