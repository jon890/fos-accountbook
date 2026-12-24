import { act, fireEvent, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { confirmRecurringExpenseAction } from "@/actions/recurring-expense";
import { publishScreenFamily } from "@/components/families/screen-family";
import { PendingConfirmationList } from "@/components/recurring-expense/PendingConfirmationList";
import { useAppRouter } from "@/lib/client/navigation";
import { ActionError, type ActionResult } from "@/lib/errors/action-error";
import type { PendingConfirmation } from "@/types/recurring-expense";
import { toast } from "sonner";

jest.mock("@/actions/recurring-expense", () => ({ confirmRecurringExpenseAction: jest.fn() }));
jest.mock("@/lib/client/navigation", () => ({ useAppRouter: jest.fn() }));
jest.mock("@/hooks/useMediaQuery", () => ({ useMediaQuery: () => true }));
jest.mock("sonner", () => ({ toast: { success: jest.fn(), error: jest.fn() } }));

const mockConfirm = jest.mocked(confirmRecurringExpenseAction);
const refresh = jest.fn();

const carTax: PendingConfirmation = {
  recurringExpenseUuid: "3f2b8c1e-6d4a-4b7e-9c2f-1a5d8e7b6c40",
  name: "자동차세",
  amount: 150000,
  categoryUuid: "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
  category: null,
  yearMonth: "2027-01",
  dueDate: "2027-01-03",
};

const amount = () => screen.getByLabelText("낸 금액 (원)");
const date = () => screen.getByLabelText("낸 날짜");
const save = () => screen.getByRole("button", { name: "기록" });
const openButton = () => screen.getByRole("button", { name: /자동차세 1월 3일 납부 확인하고 기록/ });

function openDialog(item = carTax) {
  const view = render(<PendingConfirmationList items={[item]} />);
  fireEvent.click(screen.getByRole("button", { name: new RegExp(`${item.name}.*확인하고 기록`) }));
  return view;
}

describe("확인 대기를 확인하고 기록", () => {
  beforeEach(() => {
    jest.clearAllMocks();
    // 한국 시간 2026-12-27 00:30. UTC 로는 아직 26일이다
    jest.useFakeTimers({ now: new Date("2026-12-26T15:30:00Z"), doNotFake: ["setTimeout", "setInterval", "queueMicrotask", "nextTick", "setImmediate"] });
    jest.mocked(useAppRouter).mockReturnValue({ refresh } as unknown as ReturnType<typeof useAppRouter>);
    act(() => publishScreenFamily("family-1"));
    mockConfirm.mockResolvedValue({ success: true, data: undefined });
  });

  afterEach(() => {
    jest.useRealTimers();
    act(() => publishScreenFamily(null));
  });

  it("설정 금액과 예정일을 채워 열고, 고치지 않으면 그대로 기록한다", async () => {
    openDialog();

    expect(screen.getByText("자동차세 · 1월 3일 납부 예정")).toBeInTheDocument();
    expect(amount()).toHaveValue(150000);
    expect(date()).toHaveValue("2027-01-03");

    await userEvent.setup().click(save());

    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
    expect(mockConfirm).toHaveBeenCalledWith(
      carTax.recurringExpenseUuid,
      { yearMonth: "2027-01", amount: 150000, date: "2027-01-03" },
      "family-1",
    );
    expect(toast.success).toHaveBeenCalledWith("고정지출을 기록했어요");
  });

  it("금액과 날짜를 고쳐도 납부 달은 예정한 달로 보낸다", async () => {
    openDialog();

    fireEvent.change(amount(), { target: { value: "155610" } });
    fireEvent.change(date(), { target: { value: "2026-12-27" } });
    await userEvent.setup().click(save());

    await waitFor(() =>
      expect(mockConfirm).toHaveBeenCalledWith(
        carTax.recurringExpenseUuid,
        { yearMonth: "2027-01", amount: 155610, date: "2026-12-27" },
        "family-1",
      ),
    );
  });

  it("날짜는 납부 달의 전달 1일부터 예정일까지 고르고, 벗어나면 막는다", () => {
    openDialog();

    expect(date()).toHaveAttribute("min", "2026-12-01");
    expect(date()).toHaveAttribute("max", "2027-01-03");
    for (const outside of ["2026-11-30", "2027-01-04"]) {
      fireEvent.change(date(), { target: { value: outside } });
      expect(save()).toBeDisabled();
      expect(screen.getByText("12월 1일부터 1월 3일까지 고를 수 있어요")).toBeInTheDocument();
    }
    fireEvent.change(date(), { target: { value: "2026-12-01" } });
    expect(save()).toBeEnabled();
  });

  it("예정일이 지났으면 한국 시간 오늘까지 고를 수 있다", () => {
    openDialog({ ...carTax, yearMonth: "2026-12", dueDate: "2026-12-20" });

    expect(date()).toHaveValue("2026-12-20");
    expect(date()).toHaveAttribute("min", "2026-11-01");
    expect(date()).toHaveAttribute("max", "2026-12-27");
  });

  it.each([
    ["", "금액을 입력해 주세요"],
    ["0", "금액은 0보다 커야 합니다"],
    ["100.123", "금액은 정수 10자리, 소수 2자리까지 입력할 수 있습니다"],
  ])("금액이 「%s」 이면 이유를 보이고 기록을 막는다", (value, message) => {
    openDialog();

    fireEvent.change(amount(), { target: { value } });

    expect(screen.getByText(message)).toBeInTheDocument();
    expect(save()).toBeDisabled();
  });

  it("다른 사람이 먼저 기록했으면 알리고 창을 닫은 뒤 목록을 새로 읽는다", async () => {
    mockConfirm.mockResolvedValue(new ActionError("RE003").toFailureResult());
    openDialog();

    await userEvent.setup().click(save());

    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
    expect(toast.error).toHaveBeenCalledWith("이미 기록한 항목이에요");
    expect(refresh).toHaveBeenCalledTimes(1);
  });

  it("그 밖의 실패는 고친 값을 남긴 채 알린다", async () => {
    mockConfirm.mockResolvedValue(new ActionError("C004").toFailureResult());
    openDialog();
    fireEvent.change(amount(), { target: { value: "155610" } });

    await userEvent.setup().click(save());

    await waitFor(() => expect(toast.error).toHaveBeenCalled());
    expect(amount()).toHaveValue(155610);
    expect(save()).toBeEnabled();
    expect(refresh).not.toHaveBeenCalled();
  });

  it("화면의 가족이 바뀌어 거절되면 알리고 창을 닫는다", async () => {
    mockConfirm.mockResolvedValue(new ActionError("F003", "가족이 바뀌었습니다").toFailureResult());
    openDialog();

    await userEvent.setup().click(save());

    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
    expect(toast.error).toHaveBeenCalledWith("가족이 바뀌었습니다");
  });

  it("기록하는 동안에는 다시 누를 수 없고, 그 사이 목록이 비어도 성공을 알린다", async () => {
    let finish: (result: ActionResult<void>) => void = () => {};
    mockConfirm.mockReturnValue(new Promise((resolve) => (finish = resolve)));
    const { rerender } = openDialog();

    fireEvent.click(save());
    expect(screen.getByRole("button", { name: "기록 중..." })).toBeDisabled();
    rerender(<PendingConfirmationList items={[]} />);
    await act(async () => finish({ success: true, data: undefined }));

    expect(mockConfirm).toHaveBeenCalledTimes(1);
    expect(toast.success).toHaveBeenCalledTimes(1);
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    expect(screen.queryByRole("heading", { name: /확인 대기/ })).not.toBeInTheDocument();
  });

  it("기록하는 동안에는 ESC 와 닫기 버튼으로 닫히지 않고, 끝나면 다시 닫을 수 있다", async () => {
    let finish: (result: ActionResult<void>) => void = () => {};
    mockConfirm.mockReturnValue(new Promise((resolve) => (finish = resolve)));
    const user = userEvent.setup();
    openDialog();

    await user.click(save());
    await user.keyboard("{Escape}");
    await user.click(screen.getByRole("button", { name: /close|닫기/i }));
    expect(screen.getByRole("dialog")).toBeInTheDocument();

    await act(async () => finish(new ActionError("C004").toFailureResult()));
    await user.keyboard("{Escape}");
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
  });

  it("고치다 닫고 다시 열면 설정 금액에서 시작한다", async () => {
    openDialog();
    fireEvent.change(amount(), { target: { value: "1" } });
    await userEvent.setup().click(screen.getByRole("button", { name: "취소" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());

    fireEvent.click(openButton());

    expect(amount()).toHaveValue(150000);
  });
});
