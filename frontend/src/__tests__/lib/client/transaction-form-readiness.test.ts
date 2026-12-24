import { getMissingField } from "@/lib/client/transaction-form-readiness";

describe("getMissingField", () => {
  const validExpense = {
    type: "expense" as const,
    amount: 1000,
    categoryUuid: "category-1",
    date: "2026-10-02",
    name: "",
    dayOfMonth: undefined,
  };

  it("지출과 수입은 금액, 카테고리, 날짜 순서로 확인한다", () => {
    expect(getMissingField({ ...validExpense, amount: 0 })).toBe("amount");
    expect(getMissingField({ ...validExpense, amount: Number.NaN })).toBe("amount");
    expect(getMissingField({ ...validExpense, amount: Number.POSITIVE_INFINITY })).toBe("amount");
    expect(getMissingField({ ...validExpense, categoryUuid: null })).toBe("category");
    expect(getMissingField({ ...validExpense, date: "" })).toBe("date");
    expect(getMissingField({ ...validExpense, type: "income" })).toBeNull();
  });

  it("정기 지출은 금액, 카테고리, 이름, 납부하는 달, 납부일 순서로 확인한다", () => {
    const validRecurring = {
      ...validExpense,
      type: "recurring" as const,
      name: "월세",
      payMonths: [6, 12],
      dayOfMonth: 31,
    };

    expect(getMissingField({ ...validRecurring, amount: 0 })).toBe("amount");
    expect(getMissingField({ ...validRecurring, categoryUuid: null })).toBe("category");
    expect(getMissingField({ ...validRecurring, name: " " })).toBe("name");
    expect(getMissingField({ ...validRecurring, payMonths: [], dayOfMonth: 0 })).toBe("payMonths");
    expect(getMissingField({ ...validRecurring, dayOfMonth: 0 })).toBe("dayOfMonth");
    expect(getMissingField({ ...validRecurring, dayOfMonth: 32 })).toBe("dayOfMonth");
    expect(getMissingField({ ...validRecurring, dayOfMonth: 15.5 })).toBe("dayOfMonth");
    expect(getMissingField({ ...validRecurring, dayOfMonth: undefined, lastDay: true })).toBeNull();
    expect(getMissingField(validRecurring)).toBeNull();
  });

  it("정기 수입은 1~31일 또는 말일을 받고 납부하는 달은 묻지 않는다", () => {
    const validIncome = {
      ...validExpense,
      type: "recurring" as const,
      name: "월급",
      dayOfMonth: 31,
      recurringKind: "income" as const,
    };

    expect(getMissingField(validIncome)).toBeNull();
    expect(getMissingField({ ...validIncome, dayOfMonth: 32 })).toBe("incomeDayOfMonth");
    expect(getMissingField({ ...validIncome, dayOfMonth: undefined })).toBe("incomeDayOfMonth");
    expect(getMissingField({ ...validIncome, dayOfMonth: undefined, lastDay: true })).toBeNull();
    expect(getMissingField({ ...validIncome, name: " ", lastDay: true })).toBe("name");
  });

  it("환급액이 결제 금액보다 크면 막고, 같으면 저장할 수 있다", () => {
    const refunded = { ...validExpense, amount: 69200, refundedOn: "2026-12-05" };

    expect(getMissingField({ ...refunded, refundAmount: 70000 })).toBe("refundAmount");
    expect(getMissingField({ ...refunded, refundAmount: 69200 })).toBeNull();
    expect(getMissingField({ ...refunded, refundAmount: 49200, amount: 40000 })).toBe("refundAmount");
    expect(getMissingField({ ...refunded, refundAmount: 100.55, amount: 100.55 })).toBeNull();
  });

  it("환급액이 있으면 환급받은 날짜가 있어야 하고, 없으면 묻지 않는다", () => {
    expect(getMissingField({ ...validExpense, refundAmount: 500, refundedOn: "" })).toBe("refundedOn");
    expect(getMissingField({ ...validExpense, refundAmount: 0, refundedOn: "" })).toBeNull();
  });

  it("지출에 적다 만 환급은 수입과 정기 등록을 막지 않는다", () => {
    const refund = { refundAmount: 70000, refundedOn: "" };

    expect(getMissingField({ ...validExpense, ...refund, type: "income" })).toBeNull();
    expect(
      getMissingField({ ...validExpense, ...refund, type: "recurring", name: "월세", payMonths: [1], dayOfMonth: 1 }),
    ).toBeNull();
  });
});
