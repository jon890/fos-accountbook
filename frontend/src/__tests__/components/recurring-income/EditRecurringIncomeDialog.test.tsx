jest.mock("@/actions/category/get-categories-action", () => ({ getFamilyCategoriesAction: jest.fn() }));
jest.mock("@/actions/recurring-income", () => ({
  updateRecurringIncomeAction: jest.fn(),
  endRecurringIncomeAction: jest.fn(),
}));
jest.mock("sonner", () => ({ toast: { success: jest.fn(), error: jest.fn() } }));
jest.mock("@/hooks/useMediaQuery", () => ({ useMediaQuery: jest.fn(() => true) }));

import { getFamilyCategoriesAction } from "@/actions/category/get-categories-action";
import {
  endRecurringIncomeAction,
  updateRecurringIncomeAction,
} from "@/actions/recurring-income";
import { publishScreenFamily } from "@/components/families/screen-family";
import { EditRecurringIncomeDialog } from "@/components/recurring-income/EditRecurringIncomeDialog";
import type { RecurringIncome } from "@/types/recurring-income";
import { act, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { toast } from "sonner";

class ResizeObserverMock {
  observe() {}
  unobserve() {}
  disconnect() {}
}
Object.defineProperty(global, "ResizeObserver", { writable: true, value: ResizeObserverMock });

const UUID = "3f2b8c1e-6d4a-4b7e-9c2f-1a5d8e7b6c40";
const SALARY = "a1b2c3d4-e5f6-7890-abcd-ef1234567890";
const income: RecurringIncome = {
  uuid: UUID,
  name: "월급",
  amount: 3200000,
  categoryUuid: SALARY,
  category: { uuid: SALARY, name: "급여", icon: "💵", color: "#22c55e" },
  schedule: { kind: "DAY_OF_MONTH", dayOfMonth: 25 },
  processedForMonth: false,
};

const mockUpdate = jest.mocked(updateRecurringIncomeAction);
const mockEnd = jest.mocked(endRecurringIncomeAction);
const onOpenChange = jest.fn();

beforeEach(() => {
  jest.clearAllMocks();
  publishScreenFamily("family-1");
  jest.mocked(getFamilyCategoriesAction).mockResolvedValue({
    success: true,
    data: [
      {
        uuid: SALARY,
        familyUuid: "family-1",
        type: "INCOME",
        name: "급여",
        icon: "💵",
        createdAt: "2026-01-01T00:00:00Z",
        updatedAt: "2026-01-01T00:00:00Z",
      },
    ],
  });
  mockUpdate.mockResolvedValue({ success: true, data: income });
  mockEnd.mockResolvedValue({ success: true, data: undefined });
});

afterEach(() => act(() => publishScreenFamily(null)));

async function openDialog() {
  const user = userEvent.setup();
  render(<EditRecurringIncomeDialog open onOpenChange={onOpenChange} recurringIncome={income} />);
  await screen.findByText("급여");
  return user;
}

describe("EditRecurringIncomeDialog", () => {
  it("이름만 바꾸면 이름만 보낸다", async () => {
    const user = await openDialog();

    const name = screen.getByLabelText(/이름/);
    await user.clear(name);
    await user.type(name, "보너스 포함 월급");
    await user.click(screen.getByRole("button", { name: "정기 수입 수정" }));

    await waitFor(() =>
      expect(mockUpdate).toHaveBeenCalledWith(UUID, { name: "보너스 포함 월급" }, "family-1"),
    );
    expect(onOpenChange).toHaveBeenCalledWith(false);
  });

  it("말일로 바꾸면 말일 일정을 보내고 내일부터 적용된다고 안내한다", async () => {
    const user = await openDialog();

    await user.click(screen.getByRole("switch", { name: "매월 말일" }));
    expect(screen.getByText("일정을 바꾸면 내일부터 새 날짜가 적용돼요")).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "정기 수입 수정" }));

    await waitFor(() =>
      expect(mockUpdate).toHaveBeenCalledWith(UUID, { schedule: { kind: "LAST_DAY" } }, "family-1"),
    );
  });

  it("바꾼 것이 없으면 API 를 부르지 않고 닫는다", async () => {
    const user = await openDialog();

    await user.click(screen.getByRole("button", { name: "정기 수입 수정" }));

    expect(mockUpdate).not.toHaveBeenCalled();
    expect(onOpenChange).toHaveBeenCalledWith(false);
  });

  it("연 때의 가족을 보내고, 가족이 달라 거절되면 알리고 창을 닫는다", async () => {
    const message = "다른 곳에서 가족을 바꿔 저장하지 않았습니다";
    mockUpdate.mockResolvedValue({ success: false, error: { code: "F003", message } });
    const user = await openDialog();

    await user.type(screen.getByLabelText(/이름/), " 인상");
    act(() => publishScreenFamily("family-2"));
    await user.click(screen.getByRole("button", { name: "정기 수입 수정" }));

    await waitFor(() => expect(onOpenChange).toHaveBeenCalledWith(false));
    expect(mockUpdate).toHaveBeenCalledWith(UUID, { name: "월급 인상" }, "family-1");
    expect(toast.error).toHaveBeenCalledTimes(1);
    expect(toast.error).toHaveBeenCalledWith(message);
  });

  it("종료는 확인 뒤에만 부른다", async () => {
    const user = await openDialog();

    await user.click(screen.getByRole("button", { name: "종료" }));
    expect(mockEnd).not.toHaveBeenCalled();
    expect(screen.getByText("이 정기 수입을 종료할까요? 이미 기록된 수입은 그대로 남아요.")).toBeInTheDocument();

    const confirm = screen.getAllByRole("button", { name: "종료" }).at(-1)!;
    await user.click(confirm);

    await waitFor(() => expect(mockEnd).toHaveBeenCalledWith(UUID));
    expect(onOpenChange).toHaveBeenCalledWith(false);
  });
});
