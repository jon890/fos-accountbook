import { render, screen, within } from "@testing-library/react";
import { RecurringExpenseList } from "@/components/recurring-expense/RecurringExpenseList";
import type {
  PendingConfirmation,
  RecurringExpense,
  RecurringExpenseMonthStatus,
} from "@/types/recurring-expense";

jest.mock("@/components/transactions/dialogs/EditTransactionDialog", () => ({
  EditTransactionDialog: () => null,
}));
jest.mock("@/components/recurring-expense/ConfirmRecurringExpenseDialog", () => ({
  ConfirmRecurringExpenseDialog: () => null,
}));

const category = { uuid: "a1b2c3d4-e5f6-7890-abcd-ef1234567890", name: "차량", icon: "🚗", color: "#22c55e" };
const carTax: RecurringExpense = {
  uuid: "3f2b8c1e-6d4a-4b7e-9c2f-1a5d8e7b6c40",
  familyUuid: "family-1",
  categoryUuid: category.uuid,
  category,
  name: "자동차세",
  amount: 150000,
  dayOfMonth: 31,
  lastDay: true,
  payMonths: [6, 12],
  recordMode: "CONFIRM",
  dueDate: "2026-06-30",
  monthStatus: "PENDING",
  status: "ACTIVE",
  createdAt: "2026-01-01T00:00:00Z",
  updatedAt: "2026-01-01T00:00:00Z",
};
const rent: RecurringExpense = {
  ...carTax,
  uuid: "4f2b8c1e-6d4a-4b7e-9c2f-1a5d8e7b6c41",
  name: "월세",
  amount: 50000,
  dayOfMonth: 25,
  lastDay: false,
  payMonths: [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12],
  recordMode: "AUTO",
  dueDate: "2026-06-25",
  monthStatus: "RECORDED",
};
const pending: PendingConfirmation = {
  recurringExpenseUuid: carTax.uuid,
  name: "자동차세",
  amount: 150000,
  categoryUuid: category.uuid,
  category,
  yearMonth: "2026-06",
  dueDate: "2026-06-30",
};

function renderList({
  items = [rent, carTax],
  total = 200000,
  month = "2026-06",
  isCurrentMonth = true,
  pendingConfirmations = [] as PendingConfirmation[],
} = {}) {
  return render(
    <RecurringExpenseList
      data={{ items, totalMonthlyAmount: total, pendingConfirmations }}
      month={month}
      isCurrentMonth={isCurrentMonth}
    />,
  );
}

describe("RecurringExpenseList", () => {
  it("합계 이름에 조회한 달을 넣고 받은 합계를 그대로 보인다", () => {
    const { unmount } = renderList();
    expect(screen.getByText("6월 고정비").parentElement).toHaveTextContent("₩200,000");
    unmount();

    renderList({ total: 50000, month: "2026-07", isCurrentMonth: false });
    expect(screen.getByText("7월 고정비").parentElement).toHaveTextContent("₩50,000");
  });

  it("납부하는 달과 날짜, 기록 방식을 보인다", () => {
    renderList();

    expect(screen.getByText("매월 25일 · 자동 기록")).toBeInTheDocument();
    expect(screen.getByText("6월, 12월 말일 · 확인하고 기록")).toBeInTheDocument();
  });

  it("받은 순서를 바꾸지 않는다", () => {
    renderList();

    const [first, second] = screen.getAllByText(/^(월세|자동차세)$/);
    expect([first.textContent, second.textContent]).toEqual(["월세", "자동차세"]);
  });

  const statuses: [RecurringExpenseMonthStatus, string, string][] = [
    ["NOT_DUE", "이번 달 납부 없음", "6월 납부 없음"],
    ["RECORDED", "이번 달 반영됨", "6월 반영됨"],
    ["NOT_APPLIED", "다음 납부부터 적용", "다음 납부부터 적용"],
    ["PENDING", "확인 필요", "확인 필요"],
    ["SCHEDULED", "예정", "예정"],
    ["MISSED", "기록 안 됨", "기록 안 됨"],
  ];

  it.each(statuses)("%s 는 이번 달이면 「%s」, 다른 달이면 「%s」 로 보인다", (monthStatus, current, other) => {
    const items = [{ ...carTax, monthStatus }];
    const { unmount } = renderList({ items });
    expect(screen.getByText(current)).toBeInTheDocument();
    unmount();

    renderList({ items, isCurrentMonth: false });
    expect(screen.getByText(other)).toBeInTheDocument();
  });

  it("확인 대기를 합계보다 위에 이름, 예정일, 설정 금액과 함께 보인다", () => {
    renderList({ month: "2026-09", isCurrentMonth: false, pendingConfirmations: [pending] });

    const heading = screen.getByRole("heading", { name: "확인 대기 1건" });
    expect(
      heading.compareDocumentPosition(screen.getByText("9월 고정비")) & Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
    const row = within(screen.getByRole("listitem"));
    expect(row.getByText(/자동차세/)).toBeInTheDocument();
    expect(row.getByText(/6월 30일 납부/)).toHaveTextContent("₩150,000");
  });

  it("확인 대기가 없으면 그 칸을 보이지 않는다", () => {
    renderList();

    expect(screen.queryByRole("heading", { name: /확인 대기/ })).not.toBeInTheDocument();
  });
});
