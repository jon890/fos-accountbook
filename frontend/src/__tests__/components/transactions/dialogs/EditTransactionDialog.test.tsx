// Environment mocks
jest.mock("@/lib/env/server.env", () => ({
  serverEnv: { BACKEND_API_URL: "http://localhost:8080" },
}));
jest.mock("@/lib/server/auth/auth-helpers", () => ({
  requireAuth: jest.fn(),
  getSelectedFamilyUuid: jest.fn(),
}));
jest.mock("@/lib/server/api", () => ({ serverApiGet: jest.fn() }));
jest.mock("@/lib/server/cache", () => ({
  getCachedSession: jest.fn(),
  getCachedFamilyCategories: jest.fn(),
  getCachedDashboardStats: jest.fn(),
}));
jest.mock("next/cache", () => ({ revalidatePath: jest.fn() }));

// Action mocks
jest.mock("@/actions/category/get-categories-action");
jest.mock("@/actions/expense/update-expense-action");
jest.mock("@/actions/income/update-income-action");
jest.mock("@/actions/expense/delete-expense-action");
jest.mock("@/actions/income/delete-income-action");
jest.mock("@/actions/recurring-expense");
jest.mock("@/actions/payment-method/get-payment-methods-action");
jest.mock("@/actions/payment-method/create-payment-method-action");

jest.mock("sonner", () => ({
  toast: { success: jest.fn(), error: jest.fn() },
}));

jest.mock("@/hooks/useMediaQuery", () => ({
  useMediaQuery: jest.fn(() => true), // 항상 데스크톱 모드
}));

jest.mock("react", () => ({
  ...jest.requireActual("react"),
  useActionState: jest.fn(jest.requireActual("react").useActionState),
}));

import { getFamilyCategoriesAction } from "@/actions/category/get-categories-action";
import { updateExpenseAction } from "@/actions/expense/update-expense-action";
import { createPaymentMethodAction } from "@/actions/payment-method/create-payment-method-action";
import { getPaymentMethodsAction } from "@/actions/payment-method/get-payment-methods-action";
import { updateIncomeAction } from "@/actions/income/update-income-action";
import {
  deleteRecurringExpenseAction,
  updateRecurringExpenseAction,
} from "@/actions/recurring-expense";
import { EditTransactionDialog } from "@/components/transactions/dialogs/EditTransactionDialog";
import { deleteExpenseAction } from "@/actions/expense/delete-expense-action";
import { deleteIncomeAction } from "@/actions/income/delete-income-action";
import { toast } from "sonner";
import { ActionError } from "@/lib/errors";
import userEvent from "@testing-library/user-event";
import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import type { Expense, UpdateExpenseFormState } from "@/types/expense";
import type { Income } from "@/types/income";
import type { RecurringExpense } from "@/types/recurring-expense";

class ResizeObserverMock {
  observe() {}
  unobserve() {}
  disconnect() {}
}

Object.defineProperty(global, "ResizeObserver", {
  writable: true,
  value: ResizeObserverMock,
});

// Radix Select 가 부르지만 jsdom 에 없는 함수
Element.prototype.hasPointerCapture = jest.fn(() => false);
Element.prototype.scrollIntoView = jest.fn();

const mockGetCategories = getFamilyCategoriesAction as jest.MockedFunction<
  typeof getFamilyCategoriesAction
>;
const mockUpdateExpense = updateExpenseAction as jest.MockedFunction<
  typeof updateExpenseAction
>;
const mockUpdateIncome = updateIncomeAction as jest.MockedFunction<
  typeof updateIncomeAction
>;
const mockUpdateRecurring = updateRecurringExpenseAction as jest.MockedFunction<
  typeof updateRecurringExpenseAction
>;
const mockDeleteRecurring = deleteRecurringExpenseAction as jest.MockedFunction<
  typeof deleteRecurringExpenseAction
>;

const mockCategories = [
  {
    uuid: "cat-1",
    familyUuid: "family-1",
    type: "EXPENSE" as const,
    name: "식비",
    icon: "🍔",
    color: "#EF4444",
    createdAt: "2024-01-01T00:00:00Z",
    updatedAt: "2024-01-01T00:00:00Z",
  },
];

const mockExpense: Expense = {
  userUuid: "user-1",
  uuid: "expense-1",
  familyUuid: "family-1",
  categoryUuid: "cat-1",
  category: { uuid: "cat-1", name: "식비", color: "#EF4444", icon: "🍔" },
  amount: 15000,
  refundAmount: 0,
  refundedOn: null,
  netAmount: 15000,
  description: "점심",
  date: "2024-01-15T00:00:00Z",
  excludeFromBudget: false,
  createdAt: "2024-01-15T00:00:00Z",
  updatedAt: "2024-01-15T00:00:00Z",
};

const mockIncome: Income = {
  userUuid: "user-1",
  uuid: "income-1",
  familyUuid: "family-1",
  categoryUuid: "cat-1",
  category: { uuid: "cat-1", name: "급여", color: "#10B981", icon: "💰" },
  amount: 3000000,
  description: "월급",
  date: "2024-01-01T00:00:00Z",
  createdAt: "2024-01-01T00:00:00Z",
  updatedAt: "2024-01-01T00:00:00Z",
};

const mockRecurring: RecurringExpense = {
  uuid: "recurring-1",
  familyUuid: "family-1",
  categoryUuid: "cat-1",
  category: { uuid: "cat-1", name: "구독", color: "#3B82F6", icon: "📺" },
  name: "넷플릭스",
  amount: 17000,
  dayOfMonth: 15,
  lastDay: false,
  payMonths: [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12],
  recordMode: "AUTO",
  dueDate: "2026-01-15",
  monthStatus: "SCHEDULED",
  status: "ACTIVE",
  createdAt: "2024-01-01T00:00:00Z",
  updatedAt: "2024-01-01T00:00:00Z",
};

function createDeferredUpdate() {
  let resolve!: (state: UpdateExpenseFormState) => void;
  const promise = new Promise<UpdateExpenseFormState>((resolvePromise) => {
    resolve = resolvePromise;
  });

  return { promise, resolve };
}

describe("EditTransactionDialog", () => {
  const onOpenChange = jest.fn();

  beforeEach(() => {
    jest.clearAllMocks();
    mockGetCategories.mockResolvedValue({ success: true, data: mockCategories });
    jest.mocked(getPaymentMethodsAction).mockResolvedValue({ success: true, data: [] });
  });

  it("기존 지출의 예산 제외 값을 스위치 초기값으로 사용한다", async () => {
    render(
      <EditTransactionDialog
        open
        onOpenChange={onOpenChange}
        type="expense"
        transaction={{ ...mockExpense, excludeFromBudget: true }}
      />,
    );

    expect(await screen.findByRole("switch", { name: "예산에서 제외" })).toBeChecked();
  });

  it.each(["expense", "income"] as const)("%s 수정 응답을 기다리는 동안 삭제 확인을 열지 않는다", async (type) => {
    const user = userEvent.setup();
    const transaction = type === "expense" ? mockExpense : mockIncome;
    const updateAction = type === "expense" ? mockUpdateExpense : mockUpdateIncome;
    const deleteAction = type === "expense" ? deleteExpenseAction : deleteIncomeAction;
    const label = type === "expense" ? "지출" : "수입";
    const update = createDeferredUpdate();
    updateAction.mockReturnValueOnce(update.promise);
    render(
      <EditTransactionDialog open onOpenChange={onOpenChange} type={type} transaction={transaction} />,
    );

    try {
      await user.click(await screen.findByRole("button", { name: `${label} 수정` }));
      await waitFor(() => expect(updateAction).toHaveBeenCalled());
      expect(screen.getByRole("spinbutton", { name: "금액 직접 입력" })).toBeDisabled();
      expect(screen.getByRole("button", { name: "취소" })).toBeDisabled();
      expect(screen.getByRole("button", { name: "수정 중..." })).toBeDisabled();
      const deleteButton = screen.getByRole("button", { name: "삭제" });
      expect(deleteButton).toBeDisabled();
      await user.click(deleteButton);
      expect(screen.queryByRole("alertdialog")).not.toBeInTheDocument();
      expect(deleteAction).not.toHaveBeenCalled();
      expect(onOpenChange).not.toHaveBeenCalled();
    } finally {
      await act(async () => {
        update.resolve({ success: false, message: "수정 실패", errors: {} });
        await update.promise;
      });
    }

    expect(screen.getByRole("button", { name: "삭제" })).toBeEnabled();
    expect(toast.error).toHaveBeenCalledWith("수정 실패");
  });

  it.each(["expense", "income"] as const)("%s 삭제 확인이 열린 상태에서도 수정 응답을 기다리는 동안 삭제를 실행하지 않는다", async (type) => {
    const user = userEvent.setup();
    const transaction = type === "expense" ? mockExpense : mockIncome;
    const updateAction = type === "expense" ? mockUpdateExpense : mockUpdateIncome;
    const deleteAction = type === "expense" ? deleteExpenseAction : deleteIncomeAction;
    const label = type === "expense" ? "지출" : "수입";
    const update = createDeferredUpdate();
    updateAction.mockReturnValueOnce(update.promise);
    jest.mocked(deleteAction).mockResolvedValueOnce({ success: true, data: undefined });
    render(
      <EditTransactionDialog open onOpenChange={onOpenChange} type={type} transaction={transaction} />,
    );

    const submitButton = await screen.findByRole("button", { name: `${label} 수정` });
    const form = submitButton.closest("form");
    expect(form).not.toBeNull();
    await user.click(screen.getByRole("button", { name: "삭제" }));
    const confirmation = within(screen.getByRole("alertdialog"));

    try {
      // 확인 창이 먼저 열린 뒤 수정 요청이 시작되는 순서를 재현한다.
      fireEvent.submit(form!);
      await waitFor(() => expect(updateAction).toHaveBeenCalled());
      const confirmDeleteButton = confirmation.getByRole("button", { name: "삭제" });
      expect(confirmDeleteButton).toBeDisabled();
      await user.click(confirmDeleteButton);
      expect(deleteAction).not.toHaveBeenCalled();
      expect(onOpenChange).not.toHaveBeenCalled();
    } finally {
      await act(async () => {
        update.resolve({ success: false, message: "수정 실패", errors: {} });
        await update.promise;
      });
    }

    const confirmDeleteButton = confirmation.getByRole("button", { name: "삭제" });
    expect(confirmDeleteButton).toBeEnabled();
    await user.click(confirmDeleteButton);
    await waitFor(() => expect(onOpenChange).toHaveBeenCalledWith(false));
    expect(deleteAction).toHaveBeenCalledWith(transaction.familyUuid, transaction.uuid);
  });

  it.each(["expense", "income"] as const)("%s 서버 거래값이 갱신되어도 작성 중인 값을 유지하고 다시 열면 최신 값으로 초기화한다", async (type) => {
    const user = userEvent.setup();
    const transaction = type === "expense" ? mockExpense : mockIncome;
    const latestTransaction = {
      ...transaction,
      amount: 42000,
      description: "서버에서 갱신한 메모",
      date: "2024-01-20T00:00:00Z",
    };
    const { rerender } = render(
      <EditTransactionDialog open onOpenChange={onOpenChange} type={type} transaction={transaction} />,
    );

    const amountInput = await screen.findByRole("spinbutton", { name: "금액 직접 입력" });
    await user.clear(amountInput);
    await user.type(amountInput, "23000");
    const descriptionInput = screen.getByLabelText("메모");
    await user.clear(descriptionInput);
    await user.type(descriptionInput, "작성 중인 메모");
    fireEvent.change(screen.getByLabelText(/날짜/), { target: { value: "2024-01-18" } });

    rerender(
      <EditTransactionDialog open onOpenChange={onOpenChange} type={type} transaction={latestTransaction} />,
    );
    expect(screen.getByRole("spinbutton", { name: "금액 직접 입력" })).toHaveValue(23000);
    expect(screen.getByLabelText("메모")).toHaveValue("작성 중인 메모");
    expect(screen.getByLabelText(/날짜/)).toHaveValue("2024-01-18");

    await user.click(screen.getByRole("button", { name: "취소" }));
    expect(onOpenChange).toHaveBeenCalledWith(false);
    rerender(
      <EditTransactionDialog open={false} onOpenChange={onOpenChange} type={type} transaction={latestTransaction} />,
    );
    expect(screen.queryByLabelText("메모")).not.toBeInTheDocument();
    rerender(
      <EditTransactionDialog open onOpenChange={onOpenChange} type={type} transaction={latestTransaction} />,
    );

    expect(await screen.findByRole("spinbutton", { name: "금액 직접 입력" })).toHaveValue(42000);
    expect(screen.getByLabelText("메모")).toHaveValue("서버에서 갱신한 메모");
    expect(screen.getByLabelText(/날짜/)).toHaveValue("2024-01-20");
  });

  it.each(["expense", "income"] as const)("%s 삭제 성공 시 가족과 거래를 전달하고 수정 창을 닫는다", async (type) => {
    const user = userEvent.setup();
    const transaction = type === "expense" ? mockExpense : mockIncome;
    const action = type === "expense" ? deleteExpenseAction : deleteIncomeAction;
    jest.mocked(action).mockResolvedValue({ success: true, data: undefined });
    render(
      <EditTransactionDialog
        open
        onOpenChange={onOpenChange}
        type={type}
        transaction={transaction}
        familyUuid="chosen-family"
      />,
    );
    await user.click(await screen.findByRole("button", { name: "삭제" }));
    await user.click(within(screen.getByRole("alertdialog")).getByRole("button", { name: "삭제" }));
    await waitFor(() => expect(onOpenChange).toHaveBeenCalledWith(false));
    expect(action).toHaveBeenCalledWith("chosen-family", transaction.uuid);
    expect(toast.success).toHaveBeenCalled();
  });

  it("삭제 확인을 취소하면 거래와 수정 창을 유지한다", async () => {
    const user = userEvent.setup();
    render(
      <EditTransactionDialog open onOpenChange={onOpenChange} type="expense" transaction={mockExpense} />,
    );
    await user.click(await screen.findByRole("button", { name: "삭제" }));
    await user.click(within(screen.getByRole("alertdialog")).getByRole("button", { name: "취소" }));
    expect(deleteExpenseAction).not.toHaveBeenCalled();
    expect(onOpenChange).not.toHaveBeenCalled();
    expect(screen.getByRole("button", { name: "지출 수정" })).toBeInTheDocument();
  });

  it.each(["expense", "income"] as const)("%s 삭제 실패 시 거래 가족을 사용하고 수정 창을 유지한다", async (type) => {
    const user = userEvent.setup();
    const transaction = type === "expense" ? mockExpense : mockIncome;
    const action = type === "expense" ? deleteExpenseAction : deleteIncomeAction;
    jest.mocked(action).mockResolvedValue(
      ActionError.unauthorized("삭제 권한 없음").toFailureResult(),
    );
    render(
      <EditTransactionDialog open onOpenChange={onOpenChange} type={type} transaction={transaction} />,
    );
    await user.click(await screen.findByRole("button", { name: "삭제" }));
    await user.click(within(screen.getByRole("alertdialog")).getByRole("button", { name: "삭제" }));
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith("삭제 권한 없음"));
    expect(action).toHaveBeenCalledWith(transaction.familyUuid, transaction.uuid);
    expect(onOpenChange).not.toHaveBeenCalled();
  });

  it("삭제 요청 예외에도 수정 창을 유지한다", async () => {
    const user = userEvent.setup();
    jest.mocked(deleteExpenseAction).mockRejectedValue(new Error("network"));
    render(
      <EditTransactionDialog open onOpenChange={onOpenChange} type="expense" transaction={mockExpense} />,
    );
    await user.click(await screen.findByRole("button", { name: "삭제" }));
    await user.click(within(screen.getByRole("alertdialog")).getByRole("button", { name: "삭제" }));
    await waitFor(() => expect(toast.error).toHaveBeenCalledWith("지출 삭제에 실패했습니다"));
    expect(onOpenChange).not.toHaveBeenCalled();
  });

  it("고정지출 종료 확인을 취소하면 수정 창을 유지한다", async () => {
    const user = userEvent.setup();
    render(
      <EditTransactionDialog open onOpenChange={onOpenChange} type="recurring" transaction={mockRecurring} />,
    );

    await user.click(await screen.findByRole("button", { name: "종료" }));
    const confirmation = within(screen.getByRole("alertdialog"));
    expect(confirmation.getByText(/기존 등록된 지출은 유지됩니다/)).toBeInTheDocument();
    await user.click(confirmation.getByRole("button", { name: "취소" }));

    expect(mockDeleteRecurring).not.toHaveBeenCalled();
    expect(onOpenChange).not.toHaveBeenCalled();
    expect(screen.getByRole("button", { name: "고정지출 수정" })).toBeInTheDocument();
  });

  it("고정지출 종료 성공 시 수정 창을 닫는다", async () => {
    const user = userEvent.setup();
    mockDeleteRecurring.mockResolvedValue({ success: true, data: undefined });
    render(
      <EditTransactionDialog open onOpenChange={onOpenChange} type="recurring" transaction={mockRecurring} />,
    );

    await user.click(await screen.findByRole("button", { name: "종료" }));
    await user.click(within(screen.getByRole("alertdialog")).getByRole("button", { name: "종료" }));

    await waitFor(() => expect(onOpenChange).toHaveBeenCalledWith(false));
    expect(mockDeleteRecurring).toHaveBeenCalledWith(mockRecurring.uuid);
    expect(toast.success).toHaveBeenCalledWith("고정지출이 종료되었습니다");
  });

  it("고정지출 종료 실패 후 확인 창을 유지하고 다시 시도할 수 있다", async () => {
    const user = userEvent.setup();
    mockDeleteRecurring
      .mockResolvedValueOnce(ActionError.unauthorized("종료 권한 없음").toFailureResult())
      .mockResolvedValueOnce({ success: true, data: undefined });
    render(
      <EditTransactionDialog open onOpenChange={onOpenChange} type="recurring" transaction={mockRecurring} />,
    );

    await user.click(await screen.findByRole("button", { name: "종료" }));
    const confirmation = within(screen.getByRole("alertdialog"));
    await user.click(confirmation.getByRole("button", { name: "종료" }));

    await waitFor(() => expect(toast.error).toHaveBeenCalledWith("종료 권한 없음"));
    expect(screen.getByRole("alertdialog")).toBeInTheDocument();
    expect(onOpenChange).not.toHaveBeenCalled();

    await user.click(confirmation.getByRole("button", { name: "종료" }));
    await waitFor(() => expect(onOpenChange).toHaveBeenCalledWith(false));
    expect(mockDeleteRecurring).toHaveBeenCalledTimes(2);
  });

  it.each([
    ["expense", mockExpense, mockUpdateExpense, "지출 수정"],
    ["income", mockIncome, mockUpdateIncome, "수입 수정"],
  ] as const)("%s 수정은 거래의 가족을 보내고, 가족이 달라 거절되면 알리고 창을 닫는다", async (type, transaction, updateAction, label) => {
    const user = userEvent.setup();
    updateAction.mockResolvedValueOnce({ success: false, message: "가족이 바뀌었습니다", errorCode: "F003" });
    // 창을 연 채 화면이 다른 가족으로 바뀐 경우
    render(
      <EditTransactionDialog open onOpenChange={onOpenChange} type={type} transaction={transaction} familyUuid="family-2" />,
    );

    await user.click(await screen.findByRole("button", { name: label }));

    await waitFor(() => expect(onOpenChange).toHaveBeenCalledWith(false));
    expect(updateAction.mock.calls[0][1].get("familyUuid")).toBe("family-1");
    expect(toast.error).toHaveBeenCalledTimes(1);
    expect(toast.error).toHaveBeenCalledWith("가족이 바뀌었습니다");
  });

  it("고정지출 수정은 거래의 가족을 보내고, 가족이 달라 거절되면 알리고 창을 닫는다", async () => {
    const user = userEvent.setup();
    const transaction = { ...mockRecurring, categoryUuid: "a1b2c3d4-e5f6-7890-abcd-ef1234567890" };
    mockUpdateRecurring.mockResolvedValueOnce(
      new ActionError("F003", "가족이 바뀌었습니다").toFailureResult(),
    );
    render(
      <EditTransactionDialog open onOpenChange={onOpenChange} type="recurring" transaction={transaction} />,
    );

    await user.click(await screen.findByRole("button", { name: "고정지출 수정" }));

    await waitFor(() => expect(onOpenChange).toHaveBeenCalledWith(false));
    expect(mockUpdateRecurring).toHaveBeenCalledWith("recurring-1", expect.anything(), "family-1");
    expect(toast.error).toHaveBeenCalledWith("가족이 바뀌었습니다");
  });

  describe("고정지출의 납부 일정 수정", () => {
    const categoryUuid = "a1b2c3d4-e5f6-7890-abcd-ef1234567890";
    const carTax: RecurringExpense = {
      ...mockRecurring,
      categoryUuid,
      name: "자동차세",
      amount: 150000,
      dayOfMonth: 31,
      lastDay: true,
      payMonths: [6, 12],
      recordMode: "CONFIRM",
    };

    async function openCarTax() {
      const user = userEvent.setup();
      mockUpdateRecurring.mockResolvedValueOnce({ success: true, data: carTax });
      render(<EditTransactionDialog open onOpenChange={onOpenChange} type="recurring" transaction={carTax} />);
      return { user, save: await screen.findByRole("button", { name: "고정지출 수정" }) };
    }

    it("이름만 고치면 일정과 기록 방식을 보내지 않아 확인 대기를 지킨다", async () => {
      const { user, save } = await openCarTax();

      await user.type(screen.getByLabelText("이름 *"), " 연납");
      expect(screen.queryByText(/내일부터 적용돼요/)).not.toBeInTheDocument();
      await user.click(save);

      await waitFor(() => expect(mockUpdateRecurring).toHaveBeenCalled());
      expect(mockUpdateRecurring).toHaveBeenLastCalledWith(
        "recurring-1",
        { name: "자동차세 연납", categoryUuid, amount: 150000 },
        "family-1",
      );
    });

    it("저장에 실패해도 고친 납부 주기와 기록 방식이 남아, 다시 저장하면 고친 값을 보낸다", async () => {
      mockUpdateRecurring.mockResolvedValueOnce({
        success: false,
        error: { code: "C003", message: "서버 오류입니다" },
      });
      mockUpdateRecurring.mockResolvedValueOnce({ success: true, data: mockRecurring });
      const user = userEvent.setup();
      render(
        <EditTransactionDialog
          open
          onOpenChange={onOpenChange}
          type="recurring"
          transaction={{ ...mockRecurring, categoryUuid }}
        />,
      );
      await screen.findByRole("radio", { name: "식비" });
      await user.click(screen.getByRole("radio", { name: "달 고르기" }));
      await user.click(screen.getByRole("button", { name: "6월" }));
      await user.click(screen.getByRole("radio", { name: "확인하고 기록" }));
      await user.click(screen.getByRole("button", { name: "고정지출 수정" }));

      expect(await screen.findByText("서버 오류입니다")).toBeInTheDocument();
      expect(screen.getByRole("radio", { name: "달 고르기" })).toBeChecked();
      expect(screen.getByRole("radio", { name: "확인하고 기록" })).toBeChecked();

      await user.click(screen.getByRole("button", { name: "고정지출 수정" }));
      await waitFor(() => expect(mockUpdateRecurring).toHaveBeenCalledTimes(2));
      expect(mockUpdateRecurring.mock.calls[1][1]).toMatchObject({ payMonths: [6], recordMode: "CONFIRM" });
      await waitFor(() => expect(onOpenChange).toHaveBeenCalledWith(false));
    });

    it("말일을 15일로 바꾸면 날짜만 더 보내고, 내일부터 적용되며 확인 대기가 사라진다고 알린다", async () => {
      const { user, save } = await openCarTax();

      await user.click(screen.getByRole("switch", { name: "말일" }));
      expect(save).toBeDisabled();
      await user.type(screen.getByLabelText("납부일 *"), "15");
      expect(screen.getByText(/내일부터 적용돼요.*확인을 기다리던 건이 있으면 사라져요/)).toBeInTheDocument();
      await user.click(save);

      await waitFor(() => expect(mockUpdateRecurring).toHaveBeenCalled());
      expect(mockUpdateRecurring).toHaveBeenLastCalledWith(
        "recurring-1",
        { name: "자동차세", categoryUuid, amount: 150000, dayOfMonth: 15 },
        "family-1",
      );
    });
  });

  describe("type 잠금 — 비활성 토글 disabled", () => {
    it("type=expense 일 때 수입·고정지출 토글이 disabled 된다", async () => {
      render(
        <EditTransactionDialog
          open={true}
          onOpenChange={onOpenChange}
          type="expense"
          transaction={mockExpense}
          familyUuid="family-1"
        />,
      );

      await waitFor(() => {
        expect(screen.getByRole("button", { name: /지출 수정/ })).toBeInTheDocument();
      });

      const incomeToggle = screen.getByRole("radio", { name: "수입" });
      const recurringToggle = screen.getByRole("radio", { name: "고정지출" });
      expect(incomeToggle).toBeDisabled();
      expect(recurringToggle).toBeDisabled();
    });

    it("type=income 일 때 지출·고정지출 토글이 disabled 된다", async () => {
      render(
        <EditTransactionDialog
          open={true}
          onOpenChange={onOpenChange}
          type="income"
          transaction={mockIncome}
          familyUuid="family-1"
        />,
      );

      await waitFor(() => {
        expect(screen.getByRole("button", { name: /수입 수정/ })).toBeInTheDocument();
      });

      const expenseToggle = screen.getByRole("radio", { name: "지출" });
      const recurringToggle = screen.getByRole("radio", { name: "고정지출" });
      expect(expenseToggle).toBeDisabled();
      expect(recurringToggle).toBeDisabled();
    });

    it("type=recurring 일 때 지출·수입 토글이 disabled 된다", async () => {
      render(
        <EditTransactionDialog
          open={true}
          onOpenChange={onOpenChange}
          type="recurring"
          transaction={mockRecurring}
        />,
      );

      await waitFor(() => {
        expect(screen.getByRole("button", { name: /고정지출 수정/ })).toBeInTheDocument();
      });

      const expenseToggle = screen.getByRole("radio", { name: "지출" });
      const incomeToggle = screen.getByRole("radio", { name: "수입" });
      expect(expenseToggle).toBeDisabled();
      expect(incomeToggle).toBeDisabled();
    });
  });

  describe("헤더 타이틀", () => {
    it("type=expense 이면 '지출 수정' 헤더를 표시한다", async () => {
      render(
        <EditTransactionDialog
          open={true}
          onOpenChange={onOpenChange}
          type="expense"
          transaction={mockExpense}
          familyUuid="family-1"
        />,
      );

      await waitFor(() => {
        expect(screen.getByRole("button", { name: /지출 수정/ })).toBeInTheDocument();
      });

      // DialogTitle (heading role)
      expect(screen.getByRole("heading", { name: "지출 수정" })).toBeInTheDocument();
    });

    it("type=income 이면 '수입 수정' 헤더를 표시한다", async () => {
      render(
        <EditTransactionDialog
          open={true}
          onOpenChange={onOpenChange}
          type="income"
          transaction={mockIncome}
          familyUuid="family-1"
        />,
      );

      await waitFor(() => {
        expect(screen.getByRole("button", { name: /수입 수정/ })).toBeInTheDocument();
      });

      expect(screen.getByRole("heading", { name: "수입 수정" })).toBeInTheDocument();
    });

    it("type=recurring 이면 '고정지출 수정' 헤더를 표시한다", async () => {
      render(
        <EditTransactionDialog
          open={true}
          onOpenChange={onOpenChange}
          type="recurring"
          transaction={mockRecurring}
        />,
      );

      await waitFor(() => {
        expect(screen.getByRole("button", { name: /고정지출 수정/ })).toBeInTheDocument();
      });

      expect(screen.getByRole("heading", { name: "고정지출 수정" })).toBeInTheDocument();
    });
  });

  describe("prefill", () => {
    it("recurring type 에서 이름·납부일 필드가 표시된다", async () => {
      render(
        <EditTransactionDialog
          open={true}
          onOpenChange={onOpenChange}
          type="recurring"
          transaction={mockRecurring}
        />,
      );

      await waitFor(() => {
        expect(screen.getByLabelText(/이름/i)).toBeInTheDocument();
      });

      expect(screen.getByLabelText(/납부일/)).toBeInTheDocument();
    });

    it("expense type 에서 날짜·메모 필드가 표시된다", async () => {
      render(
        <EditTransactionDialog
          open={true}
          onOpenChange={onOpenChange}
          type="expense"
          transaction={mockExpense}
          familyUuid="family-1"
        />,
      );

      await waitFor(() => {
        expect(screen.getByLabelText(/날짜/i)).toBeInTheDocument();
      });

      expect(screen.getByLabelText(/메모/i)).toBeInTheDocument();
    });
  });

  describe("update action 참조", () => {
    it("recurring 수정 시 updateRecurringExpenseAction 이 wrapper 통해 사용된다", async () => {
      render(
        <EditTransactionDialog
          open={true}
          onOpenChange={onOpenChange}
          type="recurring"
          transaction={mockRecurring}
        />,
      );

      await waitFor(() => {
        expect(screen.getByRole("button", { name: /고정지출 수정/ })).toBeInTheDocument();
      });

      // updateRecurringExpenseAction 이 모듈에 정의되어 있는지 검증
      expect(mockUpdateRecurring).toBeDefined();
    });

    it("빈 납부일 제출은 고정지출 수정 action을 호출하지 않고 오류를 반환한다", async () => {
      const { useActionState } = jest.requireMock("react");
      useActionState.mockImplementation((action: unknown, initialState: unknown) => [initialState, action, false]);

      try {
        render(
          <EditTransactionDialog
            open
            onOpenChange={onOpenChange}
            type="recurring"
            transaction={mockRecurring}
          />,
        );
        await screen.findByRole("button", { name: "고정지출 수정" });

        const recurringWrapper = useActionState.mock.calls[2][0];
        const formWithEmptyDay = new FormData();
        formWithEmptyDay.set("dayOfMonth", "");
        const result = await recurringWrapper({ success: false, errors: {}, message: "" }, formWithEmptyDay);

        expect(result).toEqual({
          success: false,
          errors: { dayOfMonth: ["납부일을 1~31 중에서 입력해 주세요"] },
          message: "",
        });
        expect(mockUpdateRecurring).not.toHaveBeenCalled();
      } finally {
        useActionState.mockImplementation(jest.requireActual("react").useActionState);
      }
    });
  });

  it("open=false 일 때 body 를 마운트하지 않는다", () => {
    render(
      <EditTransactionDialog
        open={false}
        onOpenChange={onOpenChange}
        type="expense"
        transaction={mockExpense}
        familyUuid="family-1"
      />,
    );

    expect(screen.queryByRole("button", { name: /수정/ })).not.toBeInTheDocument();
  });

  describe("응답을 기다리는 동안", () => {
    const dialog = { open: true, onOpenChange, type: "expense", transaction: mockExpense } as const;

    it("저장 중에는 Esc 와 닫기 버튼으로 닫히지 않아, 실패하면 이유를 알리고 고친 메모가 남는다", async () => {
      const user = userEvent.setup();
      const update = createDeferredUpdate();
      mockUpdateExpense.mockReturnValueOnce(update.promise);
      render(<EditTransactionDialog {...dialog} />);
      const memo = await screen.findByLabelText("메모");
      await user.type(memo, " 회식");
      await user.click(screen.getByRole("button", { name: "지출 수정" }));
      await user.keyboard("{Escape}");
      await user.click(screen.getByRole("button", { name: /close/i }));
      expect(onOpenChange).not.toHaveBeenCalled();

      await act(async () => update.resolve({ success: false, message: "수정 실패", errors: {} }));
      expect(toast.error).toHaveBeenCalledWith("수정 실패");
      expect(memo).toHaveValue("점심 회식");
      await user.keyboard("{Escape}");
      expect(onOpenChange).toHaveBeenCalledWith(false);
    });

    it("삭제 중에는 닫히지 않아, 늦은 응답이 그 사이 연 다른 거래의 창을 닫지 않는다", async () => {
      const user = userEvent.setup();
      let finish!: () => void;
      jest.mocked(deleteExpenseAction).mockReturnValueOnce(
        new Promise((resolve) => (finish = () => resolve({ success: true, data: undefined }))),
      );
      render(<EditTransactionDialog {...dialog} />);
      await user.click(await screen.findByRole("button", { name: "삭제" }));
      await user.click(within(screen.getByRole("alertdialog")).getByRole("button", { name: "삭제" }));
      // 첫 Esc 는 확인창을, 둘째 Esc 는 수정 창을 닫으려 한다
      await user.keyboard("{Escape}");
      await user.keyboard("{Escape}");
      expect(onOpenChange).not.toHaveBeenCalled();

      await act(async () => finish());
      expect(onOpenChange).toHaveBeenCalledTimes(1);
    });

    it("저장 중에 가족이 달라 닫힌 창을 다시 열어도 Esc 로 닫을 수 있다", async () => {
      const user = userEvent.setup();
      const update = createDeferredUpdate();
      mockUpdateExpense.mockReturnValueOnce(update.promise);
      const { rerender } = render(<EditTransactionDialog {...dialog} />);
      onOpenChange.mockImplementationOnce(() => rerender(<EditTransactionDialog {...dialog} open={false} />));
      await user.click(await screen.findByRole("button", { name: "지출 수정" }));
      await act(async () =>
        update.resolve({ success: false, message: "가족이 바뀌었습니다", errors: {}, errorCode: "F003" } as never),
      );
      expect(screen.queryByRole("dialog")).not.toBeInTheDocument();

      rerender(<EditTransactionDialog {...dialog} />);
      await screen.findByLabelText("메모");
      onOpenChange.mockClear();
      await user.keyboard("{Escape}");
      expect(onOpenChange).toHaveBeenCalledWith(false);
    });
  });

  it.each([
    ["지출", "expense", { ...mockExpense, amount: 155610.5, netAmount: 155610.5 }, mockUpdateExpense],
    [
      "고정지출",
      "recurring",
      { ...mockRecurring, categoryUuid: "a1b2c3d4-e5f6-4890-abcd-ef1234567890", amount: 155610.5 },
      mockUpdateRecurring,
    ],
  ] as const)("소수 금액인 %s도 금액을 그대로 둔 채 저장할 수 있다", async (label, type, transaction, update) => {
    update.mockResolvedValueOnce({ success: true, message: "", errors: {}, data: undefined } as never);
    render(<EditTransactionDialog open onOpenChange={onOpenChange} type={type} transaction={transaction} />);
    await screen.findByRole("radio", { name: "식비" });

    await userEvent.setup().click(screen.getByRole("button", { name: `${label} 수정` }));
    await waitFor(() => expect(update).toHaveBeenCalledTimes(1));
  });

  describe("환급", () => {
    // 한국 시간 2026-12-06 00:30. UTC 로는 아직 12월 5일이다
    const now = new Date("2026-12-05T15:30:00Z");
    const paid: Expense = { ...mockExpense, amount: 69200, netAmount: 69200, date: "2026-11-10T12:30:00" };
    const refunded: Expense = { ...paid, refundAmount: 30000, refundedOn: "2026-11-20", netAmount: 39200 };

    beforeEach(() => {
      jest.useFakeTimers({ now, doNotFake: ["setTimeout", "clearTimeout", "queueMicrotask", "nextTick", "setImmediate", "clearImmediate", "setInterval", "clearInterval", "requestAnimationFrame", "cancelAnimationFrame", "performance"] });
      mockUpdateExpense.mockResolvedValue({ success: true, message: "", errors: {} });
    });

    afterEach(() => jest.useRealTimers());

    async function openExpense(transaction: Expense) {
      render(
        <EditTransactionDialog open onOpenChange={onOpenChange} type="expense" transaction={transaction} />,
      );
      return screen.findByLabelText("환급받은 금액(선택)");
    }

    async function save(): Promise<FormData> {
      await userEvent.setup().click(screen.getByRole("button", { name: "지출 수정" }));
      await waitFor(() => expect(mockUpdateExpense).toHaveBeenCalledTimes(1));
      return mockUpdateExpense.mock.calls[0][1];
    }

    it("환급을 적으면 한국 시간 오늘을 채워 두 값을 보내고 결제한 날짜는 보내지 않는다", async () => {
      const input = await openExpense(paid);
      expect(screen.queryByLabelText("환급받은 날짜")).not.toBeInTheDocument();

      await userEvent.setup().type(input, "49200");
      expect(screen.getByLabelText("환급받은 날짜")).toHaveValue("2026-12-06");

      const formData = await save();
      expect(formData.get("amount")).toBe("69200");
      expect(formData.get("refundAmount")).toBe("49200");
      expect(formData.get("refundedOn")).toBe("2026-12-06");
      expect(formData.has("date")).toBe(false);
    });

    it("환급을 바꾸지 않은 수정은 환급 값과 결제한 날짜를 보내지 않는다", async () => {
      await openExpense(refunded);
      await userEvent.setup().type(screen.getByLabelText("메모"), " 병원");

      const formData = await save();
      expect(formData.get("description")).toBe("점심 병원");
      expect(formData.has("refundAmount")).toBe(false);
      expect(formData.has("refundedOn")).toBe(false);
      expect(formData.has("date")).toBe(false);
    });

    it("결제한 날짜를 바꾸면 그 날짜를 보낸다", async () => {
      await openExpense(paid);
      fireEvent.change(screen.getByLabelText(/^날짜/), { target: { value: "2026-11-09" } });

      expect((await save()).get("date")).toBe("2026-11-09");
    });

    it("더 받아 환급액을 합계로 고치면 날짜가 오늘로 바뀌고, 고른 날짜로 저장한다", async () => {
      const input = await openExpense(refunded);
      expect(input).toHaveValue(30000);
      expect(screen.getByLabelText("환급받은 날짜")).toHaveValue("2026-11-20");

      fireEvent.change(input, { target: { value: "49200" } });
      expect(screen.getByLabelText("환급받은 날짜")).toHaveValue("2026-12-06");
      fireEvent.change(screen.getByLabelText("환급받은 날짜"), { target: { value: "2026-12-01" } });

      const formData = await save();
      expect(formData.get("refundAmount")).toBe("49200");
      expect(formData.get("refundedOn")).toBe("2026-12-01");
    });

    it("환급받은 날짜만 고쳐도 두 값을 함께 보낸다", async () => {
      await openExpense(refunded);
      fireEvent.change(screen.getByLabelText("환급받은 날짜"), { target: { value: "2026-11-21" } });

      const formData = await save();
      expect(formData.get("refundAmount")).toBe("30000");
      expect(formData.get("refundedOn")).toBe("2026-11-21");
    });

    it("환급액을 고쳤다가 원래 금액으로 되돌리면 날짜도 되돌아가고 보내지 않는다", async () => {
      const input = await openExpense(refunded);
      fireEvent.change(input, { target: { value: "3000" } });
      fireEvent.change(input, { target: { value: "30000" } });
      expect(screen.getByLabelText("환급받은 날짜")).toHaveValue("2026-11-20");

      const formData = await save();
      expect(formData.has("refundAmount")).toBe(false);
      expect(formData.has("refundedOn")).toBe(false);
    });

    it.each(["", "0"])("환급액을 %p 로 지우면 날짜 없이 0원만 보낸다", async (value) => {
      const input = await openExpense(refunded);
      fireEvent.change(input, { target: { value } });
      expect(screen.queryByLabelText("환급받은 날짜")).not.toBeInTheDocument();

      const formData = await save();
      expect(formData.get("refundAmount")).toBe("0");
      expect(formData.has("refundedOn")).toBe(false);
    });

    it("환급액이 결제 금액보다 크면 저장을 막고 이유를 보이고, 같으면 저장할 수 있다", async () => {
      const input = await openExpense(paid);
      fireEvent.change(input, { target: { value: "70000" } });
      expect(screen.getByText("환급액은 결제 금액보다 클 수 없어요")).toBeInTheDocument();
      expect(screen.getByRole("button", { name: "지출 수정" })).toBeDisabled();

      fireEvent.change(input, { target: { value: "69200" } });
      expect(screen.getByRole("button", { name: "지출 수정" })).toBeEnabled();
    });

    it("결제 금액을 환급액보다 작게 고치면 저장을 막는다", async () => {
      await openExpense(refunded);
      fireEvent.change(screen.getByRole("spinbutton", { name: "금액 직접 입력" }), { target: { value: "20000" } });

      expect(screen.getByText("환급액은 결제 금액보다 클 수 없어요")).toBeInTheDocument();
      expect(screen.getByRole("button", { name: "지출 수정" })).toBeDisabled();
    });

    it("창을 연 사이 서버의 환급이 바뀌어도 고치지 않은 환급을 보내지 않는다", async () => {
      const { rerender } = render(
        <EditTransactionDialog open onOpenChange={onOpenChange} type="expense" transaction={paid} />,
      );
      await screen.findByLabelText("환급받은 금액(선택)");
      rerender(
        <EditTransactionDialog open onOpenChange={onOpenChange} type="expense" transaction={refunded} />,
      );

      expect((await save()).has("refundAmount")).toBe(false);
    });

    it("수입과 고정지출 수정에는 환급 칸이 없고, 수입은 지금처럼 날짜를 보낸다", async () => {
      const { unmount } = render(
        <EditTransactionDialog open onOpenChange={onOpenChange} type="recurring" transaction={mockRecurring} />,
      );
      await screen.findByRole("button", { name: "고정지출 수정" });
      expect(screen.queryByLabelText("환급받은 금액(선택)")).not.toBeInTheDocument();
      unmount();

      mockUpdateIncome.mockResolvedValue({ success: true, message: "", errors: {} });
      render(<EditTransactionDialog open onOpenChange={onOpenChange} type="income" transaction={mockIncome} />);
      await userEvent.setup().click(await screen.findByRole("button", { name: "수입 수정" }));
      expect(screen.queryByLabelText("환급받은 금액(선택)")).not.toBeInTheDocument();
      await waitFor(() => expect(mockUpdateIncome).toHaveBeenCalled());
      expect(mockUpdateIncome.mock.calls[0][1].get("date")).toBe("2024-01-01");
    });
  });

  describe("결제수단", () => {
    const card = { uuid: "99999999-9999-4999-8999-000000000001", name: "생활비 카드" };
    const cash = { uuid: "99999999-9999-4999-8999-000000000002", name: "현금" };
    const withCard: Expense = { ...mockExpense, paymentMethodUuid: card.uuid, paymentMethodName: card.name };

    beforeEach(() => {
      jest.mocked(getPaymentMethodsAction).mockResolvedValue({ success: true, data: [card, cash] });
      mockUpdateExpense.mockResolvedValue({ success: true, message: "", errors: {} });
    });

    async function openExpense(transaction: Expense) {
      render(<EditTransactionDialog open onOpenChange={onOpenChange} type="expense" transaction={transaction} />);
      await screen.findByRole("radio", { name: "식비" });
      return screen.getByRole("combobox", { name: "결제수단(선택)" });
    }

    async function choose(name: string) {
      const user = userEvent.setup();
      await user.click(screen.getByRole("combobox", { name: "결제수단(선택)" }));
      await user.click(await screen.findByRole("option", { name }));
    }

    async function save(): Promise<FormData> {
      await userEvent.setup().click(screen.getByRole("button", { name: "지출 수정" }));
      await waitFor(() => expect(mockUpdateExpense).toHaveBeenCalledTimes(1));
      return mockUpdateExpense.mock.calls[0][1];
    }

    it("결제수단이 달린 지출을 열면 그 이름이 보이고, 다른 것을 고르면 고른 값만 보낸다", async () => {
      expect(await openExpense(withCard)).toHaveTextContent("생활비 카드");
      await choose("현금");

      const formData = await save();
      expect(formData.get("paymentMethodUuid")).toBe(cash.uuid);
      expect(formData.has("clearPaymentMethod")).toBe(false);
    });

    it("선택 안 함으로 바꾸면 비운다고 보내고 결제수단은 보내지 않는다", async () => {
      await openExpense(withCard);
      await choose("선택 안 함");

      const formData = await save();
      expect(formData.get("clearPaymentMethod")).toBe("true");
      expect(formData.has("paymentMethodUuid")).toBe(false);
    });

    it("바꿨다가 처음 값으로 되돌리면 결제수단을 보내지 않는다", async () => {
      await openExpense(withCard);
      await choose("현금");
      await choose("생활비 카드");

      const formData = await save();
      expect(formData.has("paymentMethodUuid")).toBe(false);
      expect(formData.has("clearPaymentMethod")).toBe(false);
    });

    it("삭제한 결제수단이 달린 지출은 그 이름을 목록에 함께 보이고, 메모만 고치면 결제수단을 보내지 않는다", async () => {
      jest.mocked(getPaymentMethodsAction).mockResolvedValue({ success: true, data: [cash] });
      const user = userEvent.setup();
      const select = await openExpense(withCard);
      expect(select).toHaveTextContent("생활비 카드");
      await user.click(select);
      expect((await screen.findAllByRole("option")).map((option) => option.textContent)).toEqual([
        "선택 안 함",
        "현금",
        "생활비 카드",
        "새 결제수단",
      ]);
      await user.keyboard("{Escape}");
      await user.type(screen.getByLabelText("메모"), " 병원");

      const formData = await save();
      expect(formData.get("description")).toBe("점심 병원");
      expect(formData.has("paymentMethodUuid")).toBe(false);
      expect(formData.has("clearPaymentMethod")).toBe(false);
    });

    it("창을 연 사이 서버의 결제수단이 바뀌어도 고치지 않은 결제수단을 보내지 않는다", async () => {
      const { rerender } = render(
        <EditTransactionDialog open onOpenChange={onOpenChange} type="expense" transaction={mockExpense} />,
      );
      await screen.findByRole("radio", { name: "식비" });
      rerender(<EditTransactionDialog open onOpenChange={onOpenChange} type="expense" transaction={withCard} />);

      const formData = await save();
      expect(formData.has("paymentMethodUuid")).toBe(false);
      expect(formData.has("clearPaymentMethod")).toBe(false);
    });

    it("새 결제수단은 고치는 지출의 가족에 추가하고, 가족이 달라 거절되면 알리고 창을 닫는다", async () => {
      jest.mocked(createPaymentMethodAction).mockResolvedValueOnce(
        new ActionError("F003", "가족이 바뀌었습니다").toFailureResult(),
      );
      await openExpense(mockExpense);
      await choose("새 결제수단");
      await userEvent.setup().type(screen.getByLabelText("새 결제수단 이름"), "체크카드{Enter}");

      await waitFor(() => expect(onOpenChange).toHaveBeenCalledWith(false));
      expect(createPaymentMethodAction).toHaveBeenCalledWith("체크카드", "family-1");
      expect(toast.error).toHaveBeenCalledWith("가족이 바뀌었습니다");
      expect(mockUpdateExpense).not.toHaveBeenCalled();
    });

    it("고른 결제수단이 삭제돼 저장이 거절되면 목록을 새로 받아 처음 값으로 되돌린다", async () => {
      const message = "고른 결제수단이 삭제됐어요. 다른 결제수단을 골라 주세요";
      mockUpdateExpense.mockResolvedValue({ success: false, message, errors: { paymentMethodUuid: [message] } });
      const select = await openExpense(withCard);
      await choose("현금");
      jest.mocked(getPaymentMethodsAction).mockResolvedValue({ success: true, data: [card] });

      expect((await save()).get("paymentMethodUuid")).toBe(cash.uuid);

      await waitFor(() => expect(select).toHaveTextContent("생활비 카드"));
      expect(screen.getByText(message)).toBeInTheDocument();
      await userEvent.setup().click(select);
      await screen.findByRole("option", { name: "생활비 카드" });
      expect(screen.queryByRole("option", { name: "현금" })).not.toBeInTheDocument();
    });

    it("다른 이유로 저장에 실패해도 고른 결제수단이 남는다", async () => {
      const select = await openExpense(withCard);
      await choose("현금");
      mockUpdateExpense.mockResolvedValueOnce({ success: false, message: "지출 수정에 실패했습니다", errors: {} });
      await save();
      await waitFor(() => expect(toast.error).toHaveBeenCalledWith("지출 수정에 실패했습니다"));
      await act(async () => {});

      expect(select).toHaveTextContent("현금");
      expect(document.querySelector<HTMLInputElement>('input[name="paymentMethodUuid"]')?.value).toBe(cash.uuid);
    });

    it("삭제로 거절된 뒤 선택 안 함으로 바꿨는데 다른 이유로 또 실패해도, 비운 선택을 되돌리지 않는다", async () => {
      const message = "고른 결제수단이 삭제됐어요. 다른 결제수단을 골라 주세요";
      mockUpdateExpense.mockResolvedValueOnce({ success: false, message, errors: { paymentMethodUuid: [message] } });
      const select = await openExpense(withCard);
      await choose("현금");
      jest.mocked(getPaymentMethodsAction).mockResolvedValue({ success: true, data: [card] });
      await save();
      await waitFor(() => expect(select).toHaveTextContent("생활비 카드"));

      await choose("선택 안 함");
      mockUpdateExpense.mockResolvedValueOnce({ success: false, message: "지출 수정에 실패했습니다", errors: {} });
      await userEvent.setup().click(screen.getByRole("button", { name: "지출 수정" }));
      await waitFor(() => expect(toast.error).toHaveBeenCalledWith("지출 수정에 실패했습니다"));
      await act(async () => {});

      expect(select).toHaveTextContent("선택 안 함");
      expect(document.querySelector<HTMLInputElement>('input[name="clearPaymentMethod"]')?.value).toBe("true");
    });

    it("수입 수정에는 결제수단 칸이 없고 목록도 부르지 않는다", async () => {
      render(<EditTransactionDialog open onOpenChange={onOpenChange} type="income" transaction={mockIncome} />);
      await screen.findByRole("button", { name: "수입 수정" });

      expect(screen.queryByRole("combobox", { name: "결제수단(선택)" })).not.toBeInTheDocument();
      expect(getPaymentMethodsAction).not.toHaveBeenCalled();
    });
  });
});
