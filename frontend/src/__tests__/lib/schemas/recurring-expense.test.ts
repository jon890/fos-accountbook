import {
  confirmRecurringExpenseSchema,
  recurringExpenseSchema,
  updateRecurringExpenseSchema,
} from "@/lib/schemas/recurring-expense";

const fieldErrors = (result: ReturnType<typeof recurringExpenseSchema.safeParse>) =>
  result.error?.flatten().fieldErrors;

describe("recurringExpenseSchema", () => {
  const base = {
    name: "자동차세",
    categoryUuid: "123e4567-e89b-12d3-a456-426614174000",
    amount: 150000,
    payMonths: [6, 12],
    recordMode: "CONFIRM",
  };

  it.each([0, 32, 1.5])("납부일 %s 은 안내 문구와 함께 거부한다", (dayOfMonth) => {
    expect(fieldErrors(recurringExpenseSchema.safeParse({ ...base, dayOfMonth }))?.dayOfMonth).toEqual([
      "납부일을 1~31 중에서 입력해 주세요",
    ]);
  });

  it.each([1, 29, 31])("납부일 %i일을 받는다", (dayOfMonth) => {
    expect(recurringExpenseSchema.safeParse({ ...base, dayOfMonth }).success).toBe(true);
  });

  it("납부일은 날짜와 말일 가운데 하나만 받는다", () => {
    expect(recurringExpenseSchema.safeParse({ ...base, lastDay: true }).success).toBe(true);
    expect(fieldErrors(recurringExpenseSchema.safeParse(base))).toHaveProperty("dayOfMonth");
    expect(
      fieldErrors(recurringExpenseSchema.safeParse({ ...base, lastDay: true, dayOfMonth: 31 })),
    ).toHaveProperty("dayOfMonth");
  });

  it("납부하는 달을 하나도 고르지 않으면 거부한다", () => {
    expect(
      fieldErrors(recurringExpenseSchema.safeParse({ ...base, dayOfMonth: 15, payMonths: [] }))?.payMonths,
    ).toEqual(["납부하는 달을 하나 이상 골라 주세요"]);
  });

  it.each([[[0]], [[13]], [[6, 6]]])("납부하는 달 %j 는 거부한다", (payMonths) => {
    expect(recurringExpenseSchema.safeParse({ ...base, dayOfMonth: 15, payMonths }).success).toBe(false);
  });

  it("수정은 일정을 빼고 보낼 수 있지만 말일과 날짜를 함께 보낼 수 없다", () => {
    expect(updateRecurringExpenseSchema.safeParse({ amount: 160000 }).success).toBe(true);
    expect(updateRecurringExpenseSchema.safeParse({ lastDay: true, dayOfMonth: 31 }).success).toBe(false);
  });
});

describe("confirmRecurringExpenseSchema", () => {
  const valid = { yearMonth: "2027-01", amount: 155610, date: "2027-01-03" };

  it("확인한 금액과 날짜를 받는다", () => {
    expect(confirmRecurringExpenseSchema.safeParse(valid).success).toBe(true);
    expect(confirmRecurringExpenseSchema.safeParse({ ...valid, amount: 9999999999.99 }).success).toBe(true);
  });

  it.each([
    ["0원", { amount: 0 }],
    ["소수 셋째 자리", { amount: 100.123 }],
    ["정수 11자리", { amount: 10000000000 }],
    ["없는 날짜", { date: "2027-02-30" }],
    ["빈 날짜", { date: "" }],
    ["없는 달", { yearMonth: "2027-13" }],
  ])("%s 은 거부한다", (_name, change) => {
    expect(confirmRecurringExpenseSchema.safeParse({ ...valid, ...change }).success).toBe(false);
  });
});
