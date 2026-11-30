import { render, screen } from "@testing-library/react";
import { RecurringIncomeList } from "@/components/recurring-income/RecurringIncomeList";
import type { RecurringIncome } from "@/types/recurring-income";

jest.mock("@/components/recurring-income/EditRecurringIncomeDialog", () => ({
  EditRecurringIncomeDialog: () => null,
}));

const base: RecurringIncome = {
  uuid: "3f2b8c1e-6d4a-4b7e-9c2f-1a5d8e7b6c40",
  name: "월급",
  amount: 3200000,
  categoryUuid: "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
  category: { uuid: "a1b2c3d4-e5f6-7890-abcd-ef1234567890", name: "급여", icon: "💵", color: "#22c55e" },
  schedule: { kind: "DAY_OF_MONTH", dayOfMonth: 31 },
  processedForMonth: true,
};

describe("RecurringIncomeList", () => {
  it("일정과 조회한 달의 처리 여부를 보인다", () => {
    render(
      <RecurringIncomeList
        month="2026-04"
        data={{
          items: [
            base,
            {
              ...base,
              uuid: "4f2b8c1e-6d4a-4b7e-9c2f-1a5d8e7b6c41",
              name: "월세 수입",
              schedule: { kind: "LAST_DAY", dayOfMonth: null },
              processedForMonth: false,
            },
          ],
        }}
      />,
    );

    expect(screen.getByText("매월 31일")).toBeInTheDocument();
    expect(screen.getByText("매월 말일")).toBeInTheDocument();
    expect(screen.getByText("4월 기록됨")).toBeInTheDocument();
    expect(screen.getByText("4월 기록 전")).toBeInTheDocument();
  });

  it("설정이 없으면 정기 수입 안내를 보인다", () => {
    render(<RecurringIncomeList month="2026-04" data={{ items: [] }} />);

    expect(screen.getByText("등록된 정기 수입이 없습니다")).toBeInTheDocument();
  });
});
