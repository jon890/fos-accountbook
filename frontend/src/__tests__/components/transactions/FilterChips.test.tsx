import { fireEvent, render, screen } from "@testing-library/react";
import { FilterChips } from "@/app/(authenticated)/transactions/_components/FilterChips";

const mockPush = jest.fn();
let mockQuery = "";

jest.mock("next/navigation", () => ({
  useSearchParams: () => new URLSearchParams(mockQuery),
}));
jest.mock("@/lib/client/navigation", () => ({
  useAppRouter: () => ({ push: mockPush, replace: jest.fn() }),
  useNavigationPending: () => false,
}));
jest.mock("@/lib/client/timezone-context", () => ({
  useTimeZone: () => ({ timezone: "Asia/Seoul" }),
}));

describe("FilterChips 기간 표시", () => {
  beforeEach(() => {
    jest.useFakeTimers();
    jest.setSystemTime(new Date("2026-10-15T03:00:00Z"));
    mockPush.mockClear();
    mockQuery = "";
  });

  afterEach(() => {
    jest.useRealTimers();
  });

  const periodChip = () => screen.getByRole("button", { name: "기간 필터 선택" });

  it("주소에 기간이 없으면 이번달로 표시한다", () => {
    render(<FilterChips categories={[]} />);

    expect(periodChip()).toHaveTextContent("이번달");
    expect(screen.getByRole("button", { name: "이번달" })).toHaveAttribute("aria-pressed", "true");
  });

  it("주소의 기간이 이번 달이 아니면 이번달로 표시하지 않는다", () => {
    mockQuery = "startDate=2026-04-01&endDate=2026-04-30";
    render(<FilterChips categories={[]} />);

    expect(periodChip()).toHaveTextContent("직접 설정");
    expect(screen.getByRole("button", { name: "이번달" })).toHaveAttribute("aria-pressed", "false");
  });

  it("주소가 바뀌면 직접 입력 칸의 날짜도 주소를 따른다", () => {
    mockQuery = "startDate=2026-04-01&endDate=2026-04-30";
    const view = render(<FilterChips categories={[]} />);
    fireEvent.click(periodChip());
    expect(screen.getByLabelText("시작일")).toHaveValue("2026-04-01");

    mockQuery = "startDate=2026-05-01&endDate=2026-05-31";
    view.rerender(<FilterChips categories={[]} />);

    expect(screen.getByLabelText("시작일")).toHaveValue("2026-05-01");
    expect(screen.getByLabelText("종료일")).toHaveValue("2026-05-31");
  });

  it("직접 입력한 날짜를 적용하면 그 기간으로 이동한다", () => {
    render(<FilterChips categories={[]} />);
    fireEvent.click(periodChip());
    fireEvent.change(screen.getByLabelText("시작일"), { target: { value: "2026-03-01" } });
    fireEvent.change(screen.getByLabelText("종료일"), { target: { value: "2026-03-10" } });
    fireEvent.click(screen.getByRole("button", { name: "날짜 범위 적용" }));

    expect(mockPush).toHaveBeenCalledWith("/transactions?startDate=2026-03-01&endDate=2026-03-10");
  });
});
