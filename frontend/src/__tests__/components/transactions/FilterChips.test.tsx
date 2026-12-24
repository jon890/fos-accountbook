import { fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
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

describe("FilterChips 결제수단", () => {
  const paymentMethods = [{ uuid: "p-card", name: "생활비 카드" }];

  beforeEach(() => {
    Element.prototype.hasPointerCapture = jest.fn(() => false);
    Element.prototype.scrollIntoView = jest.fn();
    mockPush.mockClear();
    mockQuery = "";
  });

  it("결제수단을 고르면 주소에 담아 이동한다", async () => {
    const user = userEvent.setup();
    mockQuery = "q=점심&limit=600";
    render(<FilterChips categories={[]} paymentMethods={paymentMethods} />);
    await user.click(screen.getByRole("combobox", { name: "결제수단 필터 선택" }));
    await user.click(await screen.findByRole("option", { name: "생활비 카드" }));

    expect(mockPush).toHaveBeenCalledWith(
      `/transactions?q=${encodeURIComponent("점심")}&paymentMethodId=p-card`,
    );
  });

  it("거르는 중이면 이름을 보이고 누르면 필터를 지운다", () => {
    mockQuery = "categoryId=c1&paymentMethodId=p-card";
    render(<FilterChips categories={[]} paymentMethods={paymentMethods} />);
    fireEvent.click(screen.getByRole("button", { name: "생활비 카드 결제수단 필터 해제" }));

    expect(mockPush).toHaveBeenCalledWith("/transactions?categoryId=c1");
  });

  it("목록에 없는 결제수단으로 걸러져 있어도 해제할 수 있다", () => {
    mockQuery = "paymentMethodId=p-deleted";
    render(<FilterChips categories={[]} paymentMethods={paymentMethods} />);

    expect(screen.getByRole("button", { name: "선택한 결제수단 결제수단 필터 해제" })).toBeInTheDocument();
  });

  it("목록이 오지 않는 수입 탭에는 결제수단 필터가 없다", () => {
    render(<FilterChips categories={[]} />);
    expect(screen.queryByRole("combobox", { name: "결제수단 필터 선택" })).not.toBeInTheDocument();
  });
});
