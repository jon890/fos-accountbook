import { fireEvent, render, screen } from "@testing-library/react";
import { TransactionsTabs } from "@/app/(authenticated)/transactions/_components/TransactionsTabs";

const mockPush = jest.fn();
jest.mock("next/navigation", () => ({
  useSearchParams: () => new URLSearchParams("tab=recurring&kind=income&startDate=2026-04-01&categoryId=expense-category&paymentMethodId=card&q=점심"),
}));
jest.mock("@/lib/client/navigation", () => ({
  useAppRouter: () => ({ push: mockPush, replace: jest.fn() }),
  useNavigationPending: () => false,
}));

describe("TransactionsTabs", () => {
  it("지출, 수입, 정기 등록, 할부 탭 네 개를 그린다", () => {
    render(<TransactionsTabs activeTab="expenses" />);

    expect(screen.getAllByRole("tab").map((tab) => tab.textContent)).toEqual([
      "지출",
      "수입",
      "정기 등록",
      "할부",
    ]);
  });

  it("할부 탭이 활성이면 할부만 선택 상태다", () => {
    render(<TransactionsTabs activeTab="installments" />);

    expect(screen.getByRole("tab", { name: "할부" })).toHaveAttribute("aria-selected", "true");
    expect(screen.getByRole("tab", { name: "지출" })).toHaveAttribute("aria-selected", "false");
  });

  it("다른 탭으로 옮기면 정기 등록 안의 종류와 카테고리, 결제수단 필터를 지우고 기간과 검색어는 유지한다", () => {
    render(<TransactionsTabs activeTab="recurring" />);

    fireEvent.click(screen.getByRole("tab", { name: "수입" }));

    expect(mockPush).toHaveBeenCalledWith(
      `/transactions?tab=incomes&startDate=2026-04-01&q=${encodeURIComponent("점심")}`,
    );
  });
});
