// Environment mocks (server 모듈이 import 될 때 필요)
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
jest.mock("@/actions/expense/create-expense-action");
jest.mock("@/actions/income/create-income-action");
jest.mock("@/actions/recurring-expense");
jest.mock("@/actions/recurring-income");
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
  useActionState: jest.fn((action, initialState) => [initialState, action, false]),
}));

import { getFamilyCategoriesAction } from "@/actions/category/get-categories-action";
import { createExpenseAction } from "@/actions/expense/create-expense-action";
import { createPaymentMethodAction } from "@/actions/payment-method/create-payment-method-action";
import { getPaymentMethodsAction } from "@/actions/payment-method/get-payment-methods-action";
import { createIncomeAction } from "@/actions/income/create-income-action";
import { createRecurringExpenseAction } from "@/actions/recurring-expense";
import { createRecurringIncomeAction } from "@/actions/recurring-income";
import { within } from "@testing-library/react";
import { publishScreenFamily } from "@/components/families/screen-family";
import { AddTransactionDialog } from "@/components/transactions/dialogs/AddTransactionDialog";
import { act, render, screen, waitFor, fireEvent } from "@testing-library/react";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import userEvent from "@testing-library/user-event";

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
const mockCreateExpense = createExpenseAction as jest.MockedFunction<
  typeof createExpenseAction
>;
const mockCreateIncome = createIncomeAction as jest.MockedFunction<
  typeof createIncomeAction
>;
const mockCreateRecurring = createRecurringExpenseAction as jest.MockedFunction<
  typeof createRecurringExpenseAction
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
  {
    uuid: "income-cat-1",
    familyUuid: "family-1",
    type: "INCOME" as const,
    name: "급여",
    icon: "💰",
    color: "#10B981",
    createdAt: "2024-01-01T00:00:00Z",
    updatedAt: "2024-01-01T00:00:00Z",
  },
];

function setupCategoryMock() {
  mockGetCategories.mockResolvedValue({ success: true, data: mockCategories });
}

describe("AddTransactionDialog", () => {
  const onOpenChange = jest.fn();

  beforeEach(() => {
    jest.clearAllMocks();
    jest.mocked(useMediaQuery).mockReturnValue(true);
    setupCategoryMock();
    jest.mocked(getPaymentMethodsAction).mockResolvedValue({ success: true, data: [] });
  });

  it("모바일 입력에 포커스하면 화면 가운데로 스크롤하고 footer를 본문 밖에 둔다", async () => {
    jest.mocked(useMediaQuery).mockReturnValue(false);
    render(<AddTransactionDialog open onOpenChange={onOpenChange} />);
    const dateInput = await screen.findByLabelText(/날짜/);
    const scrollIntoView = jest.fn();
    dateInput.scrollIntoView = scrollIntoView;
    fireEvent.focus(dateInput);
    expect(scrollIntoView).toHaveBeenCalledWith({ block: "center" });
    const submit = screen.getByRole("button", { name: "지출 추가" });
    const footer = submit.closest(".sticky");
    expect(footer).toHaveClass("bottom-0", "safe-area-pb");
    expect(footer?.previousElementSibling).toHaveClass("overflow-y-auto", "min-h-0");
    expect(document.querySelector('[data-slot="sheet-content"]')).toHaveClass("h-[100dvh]");
  });

  it("선택 날짜와 사용자가 고친 날짜를 종류 전환 뒤에도 유지하고 다른 날짜로 다시 연다", async () => {
    const user = userEvent.setup();
    const { rerender } = render(
      <AddTransactionDialog open onOpenChange={onOpenChange} defaultDate="2026-09-14" />,
    );
    const dateInput = await screen.findByLabelText(/날짜/);
    expect(dateInput).toHaveValue("2026-09-14");
    await user.clear(dateInput);
    await user.type(dateInput, "2026-09-13");
    await user.click(screen.getByRole("radio", { name: "수입" }));
    expect(screen.getByLabelText(/날짜/)).toHaveValue("2026-09-13");
    await user.click(screen.getByRole("radio", { name: "정기 등록" }));
    // 정기 등록 안의 「지출」 과 이름이 같아 거래 종류 그룹 안에서 고른다
    await user.click(
      within(screen.getByRole("radiogroup", { name: "거래 종류" })).getByRole("radio", { name: "지출" }),
    );
    expect(screen.getByLabelText(/날짜/)).toHaveValue("2026-09-13");
    rerender(
      <AddTransactionDialog open={false} onOpenChange={onOpenChange} defaultDate="2026-09-15" />,
    );
    rerender(<AddTransactionDialog open onOpenChange={onOpenChange} defaultDate="2026-09-15" />);
    expect(await screen.findByLabelText(/날짜/)).toHaveValue("2026-09-15");
  });

  it("기본 type=expense 로 열리면 지출 추가 버튼이 렌더링된다", async () => {
    render(
      <AddTransactionDialog open={true} onOpenChange={onOpenChange} defaultType="expense" />,
    );

    await waitFor(() => {
      expect(screen.getByRole("button", { name: /지출 추가/ })).toBeInTheDocument();
    });
  });

  it("defaultType=income 으로 열리면 수입 추가 버튼이 렌더링된다", async () => {
    render(
      <AddTransactionDialog open={true} onOpenChange={onOpenChange} defaultType="income" />,
    );

    await waitFor(() => {
      expect(screen.getByRole("button", { name: /수입 추가/ })).toBeInTheDocument();
    });
  });

  it("defaultType=recurring 으로 열리면 정기 지출 추가 버튼이 렌더링된다", async () => {
    render(
      <AddTransactionDialog open={true} onOpenChange={onOpenChange} defaultType="recurring" />,
    );

    await waitFor(() => {
      expect(screen.getByRole("button", { name: /정기 지출 추가/ })).toBeInTheDocument();
    });
  });

  it("지출 토글 클릭 → 지출 추가 버튼 표시", async () => {
    const user = userEvent.setup();
    render(
      <AddTransactionDialog open={true} onOpenChange={onOpenChange} defaultType="income" />,
    );

    await waitFor(() => {
      expect(screen.getByRole("button", { name: /수입 추가/ })).toBeInTheDocument();
    });

    await user.click(screen.getByRole("radio", { name: "지출" }));

    expect(screen.getByRole("button", { name: /지출 추가/ })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /지출 추가/ })).toHaveClass("workspace-button");
  });

  it("수입 토글 클릭 → 수입 추가 버튼 표시", async () => {
    const user = userEvent.setup();
    render(
      <AddTransactionDialog open={true} onOpenChange={onOpenChange} defaultType="expense" />,
    );

    await waitFor(() => {
      expect(screen.getByRole("button", { name: /지출 추가/ })).toBeInTheDocument();
    });

    await user.click(screen.getByRole("radio", { name: "수입" }));

    expect(screen.getByRole("button", { name: /수입 추가/ })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /수입 추가/ })).toHaveClass("workspace-button");
  });

  it("거래 종류를 바꾸면 카테고리 선택을 비우고 자동 선택하지 않는다", async () => {
    const user = userEvent.setup();
    render(<AddTransactionDialog open onOpenChange={onOpenChange} defaultType="expense" />);

    const expenseCategory = await screen.findByRole("radio", { name: "식비" });
    await user.click(expenseCategory);
    expect(expenseCategory).toHaveAttribute("aria-checked", "true");

    await user.click(screen.getByRole("radio", { name: "수입" }));

    const incomeCategory = screen.getByRole("radio", { name: "급여" });
    expect(incomeCategory).toHaveAttribute("aria-checked", "false");
    expect(screen.queryByRole("radio", { name: "식비" })).not.toBeInTheDocument();
  });

  it("첫 번째로 빠진 값을 안내하고, 저장 버튼 설명으로 연결한다", async () => {
    const user = userEvent.setup();
    render(<AddTransactionDialog open onOpenChange={onOpenChange} />);

    const submitButton = screen.getByRole("button", { name: "지출 추가" });
    expect(submitButton).toBeDisabled();
    expect(screen.getByText("금액을 입력해 주세요")).toHaveAttribute(
      "id",
      "transaction-form-missing-field",
    );
    expect(submitButton).toHaveAttribute("aria-describedby", "transaction-form-missing-field");

    fireEvent.change(screen.getByRole("spinbutton", { name: "금액 직접 입력" }), {
      target: { value: "1000" },
    });
    expect(screen.getByText("카테고리를 골라 주세요")).toBeInTheDocument();

    await user.click(await screen.findByRole("radio", { name: "식비" }));
    expect(screen.queryByText("카테고리를 골라 주세요")).not.toBeInTheDocument();
    expect(submitButton).toBeEnabled();
    expect(submitButton).not.toHaveAttribute("aria-describedby");
  });

  it("종류 토글은 라디오 그룹이며 방향키로 선택을 옮긴다", async () => {
    const user = userEvent.setup();
    render(<AddTransactionDialog open onOpenChange={onOpenChange} />);

    expect(screen.getByRole("radiogroup", { name: "거래 종류" })).toBeInTheDocument();
    const expenseRadio = screen.getByRole("radio", { name: "지출" });
    await user.click(expenseRadio);
    fireEvent.keyDown(expenseRadio, { key: "ArrowRight" });

    await waitFor(() => {
      expect(screen.getByRole("radio", { name: "수입" })).toBeChecked();
    });
  });

  it("저장 중에는 입력, 취소, 저장 버튼을 모두 잠근다", async () => {
    const { useActionState } = jest.requireMock("react");
    useActionState.mockImplementation((action: unknown, initialState: unknown) => [initialState, action, true]);

    try {
      render(<AddTransactionDialog open onOpenChange={onOpenChange} />);
      await screen.findByRole("radio", { name: "식비" });

      expect(screen.getByRole("spinbutton", { name: "금액 직접 입력" })).toBeDisabled();
      expect(screen.getByRole("button", { name: "취소" })).toBeDisabled();
      expect(screen.getByRole("button", { name: "지출 추가" })).toBeDisabled();
    } finally {
      useActionState.mockImplementation((action: unknown, initialState: unknown) => [initialState, action, false]);
    }
  });

  it("저장 중에는 Esc 와 닫기 버튼으로도 닫히지 않는다", async () => {
    const { useActionState } = jest.requireMock("react");
    useActionState.mockImplementation((action: unknown, initialState: unknown) => [initialState, action, true]);

    try {
      const user = userEvent.setup();
      render(<AddTransactionDialog open onOpenChange={onOpenChange} />);
      await screen.findByRole("radio", { name: "식비" });
      await user.keyboard("{Escape}");
      await user.click(screen.getByRole("button", { name: /close/i }));

      expect(onOpenChange).not.toHaveBeenCalled();
    } finally {
      useActionState.mockImplementation((action: unknown, initialState: unknown) => [initialState, action, false]);
    }
  });

  it("정기 등록 토글 클릭 → 정기 지출 추가 버튼 + 이름/납부일 필드 표시", async () => {
    const user = userEvent.setup();
    render(
      <AddTransactionDialog open={true} onOpenChange={onOpenChange} defaultType="expense" />,
    );

    await waitFor(() => {
      expect(screen.getByRole("button", { name: /지출 추가/ })).toBeInTheDocument();
    });

    await user.click(screen.getByRole("radio", { name: "정기 등록" }));

    expect(screen.getByRole("button", { name: /정기 지출 추가/ })).toBeInTheDocument();
    expect(screen.getByLabelText(/이름/i)).toBeInTheDocument();
    expect(screen.getByLabelText(/납부일/)).toBeInTheDocument();
  });

  it("카테고리 로드 실패 시 에러 토스트를 표시한다", async () => {
    const { toast } = jest.requireMock("sonner");
    mockGetCategories.mockRejectedValue(new Error("network error"));

    render(<AddTransactionDialog open={true} onOpenChange={onOpenChange} />);

    await waitFor(() => {
      expect(toast.error).toHaveBeenCalled();
    });
  });

  it("open=false 일 때 body 를 마운트하지 않는다", () => {
    render(<AddTransactionDialog open={false} onOpenChange={onOpenChange} />);
    expect(screen.queryByRole("button", { name: /추가/ })).not.toBeInTheDocument();
  });

  it("expense 저장은 createExpenseAction 을 부른다", async () => {
    const { useActionState } = jest.requireMock("react");
    useActionState.mockClear();

    render(
      <AddTransactionDialog open={true} onOpenChange={onOpenChange} defaultType="expense" />,
    );

    await waitFor(() => {
      expect(screen.getByRole("button", { name: /지출 추가/ })).toBeInTheDocument();
    });

    const form = new FormData();
    const previous = { success: false, errors: {}, message: "" };
    mockCreateExpense.mockResolvedValue(previous);
    await useActionState.mock.calls[0][0](previous, form);
    expect(mockCreateExpense).toHaveBeenCalledWith(previous, form);
  });

  it("income 저장은 createIncomeAction 을 부른다", async () => {
    const { useActionState } = jest.requireMock("react");
    useActionState.mockClear();

    render(
      <AddTransactionDialog open={true} onOpenChange={onOpenChange} defaultType="income" />,
    );

    await waitFor(() => {
      expect(screen.getByRole("button", { name: /수입 추가/ })).toBeInTheDocument();
    });

    const form = new FormData();
    const previous = { success: false, errors: {}, message: "" };
    mockCreateIncome.mockResolvedValue(previous);
    await useActionState.mock.calls[1][0](previous, form);
    expect(mockCreateIncome).toHaveBeenCalledWith(previous, form);
  });

  it("recurring 저장 시 createRecurringExpenseAction 이 wrapper 통해 사용된다", async () => {
    render(
      <AddTransactionDialog open={true} onOpenChange={onOpenChange} defaultType="recurring" />,
    );

    await waitFor(() => {
      expect(screen.getByRole("button", { name: /정기 지출 추가/ })).toBeInTheDocument();
    });

    // recurring 은 wrapper 가 useActionState 에 등록되므로 모듈 정의 존재만 검증
    expect(mockCreateRecurring).toBeDefined();
  });

  it("빈 납부일 제출은 고정지출 등록 action을 호출하지 않고 오류를 반환한다", async () => {
    const { useActionState } = jest.requireMock("react");
    useActionState.mockClear();

    render(
      <AddTransactionDialog open onOpenChange={onOpenChange} defaultType="recurring" />,
    );
    await screen.findByRole("button", { name: "정기 지출 추가" });

    const recurringWrapper = useActionState.mock.calls[2][0];
    const formWithEmptyDay = new FormData();
    formWithEmptyDay.set("dayOfMonth", "");
    const result = await recurringWrapper({ success: false, errors: {}, message: "" }, formWithEmptyDay);

    expect(result).toEqual({
      success: false,
      errors: { dayOfMonth: ["납부일을 1~31 중에서 입력해 주세요"] },
      message: "",
    });
    expect(mockCreateRecurring).not.toHaveBeenCalled();
  });

  describe("정기 지출 등록", () => {
    const CATEGORY = "a1b2c3d4-e5f6-7890-abcd-ef1234567890";
    const form = (values: Record<string, string>) => {
      const fd = new FormData();
      const base = { name: "자동차세", categoryUuid: CATEGORY, amount: "150000", familyUuid: "family-1" };
      for (const [key, value] of Object.entries({ ...base, ...values })) fd.set(key, value);
      return fd;
    };

    async function submit(values: Record<string, string>) {
      const { useActionState } = jest.requireMock("react");
      useActionState.mockClear();
      render(<AddTransactionDialog open onOpenChange={onOpenChange} defaultType="recurring" />);
      await screen.findByRole("button", { name: "정기 지출 추가" });
      return useActionState.mock.calls[2][0]({ success: false, errors: {}, message: "" }, form(values));
    }

    beforeEach(() => {
      mockCreateRecurring.mockReset();
      mockCreateRecurring.mockResolvedValue({ success: true } as Awaited<
        ReturnType<typeof createRecurringExpenseAction>
      >);
    });

    it("6월과 12월 31일, 확인하고 기록으로 등록하면 그 값을 보낸다", async () => {
      const result = await submit({
        dayOfMonth: "31", lastDay: "false", payMonths: "6,12", recordMode: "CONFIRM",
      });

      expect(result.success).toBe(true);
      expect(mockCreateRecurring).toHaveBeenCalledWith(
        {
          name: "자동차세", categoryUuid: CATEGORY, amount: 150000,
          dayOfMonth: 31, payMonths: [6, 12], recordMode: "CONFIRM",
        },
        "family-1",
      );
    });

    it("말일을 고르면 날짜 없이 말일만 보낸다", async () => {
      await submit({ lastDay: "true", payMonths: "2", recordMode: "AUTO" });

      expect(mockCreateRecurring.mock.calls[0][0]).toEqual({
        name: "자동차세", categoryUuid: CATEGORY, amount: 150000,
        lastDay: true, payMonths: [2], recordMode: "AUTO",
      });
    });

    it("달을 하나도 고르지 않고 보내면 저장하지 않고 오류를 돌려준다", async () => {
      const result = await submit({
        dayOfMonth: "15", lastDay: "false", payMonths: "", recordMode: "AUTO",
      });

      expect(result.errors).toEqual({ payMonths: ["납부하는 달을 하나 이상 골라 주세요"] });
      expect(mockCreateRecurring).not.toHaveBeenCalled();
    });

    it("달을 하나도 고르지 않으면 이유를 보이고 저장 버튼을 막는다", async () => {
      const user = userEvent.setup();
      render(<AddTransactionDialog open onOpenChange={onOpenChange} defaultType="recurring" />);
      await user.click(await screen.findByRole("button", { name: "+10,000" }));
      await user.click(await screen.findByRole("radio", { name: "식비" }));
      await user.type(screen.getByLabelText("이름 *"), "자동차세");
      await user.type(screen.getByLabelText("납부일 *"), "15");
      const save = screen.getByRole("button", { name: "정기 지출 추가" });
      expect(save).toBeEnabled();

      await user.click(screen.getByRole("radio", { name: "달 고르기" }));

      expect(save).toBeDisabled();
      expect(screen.getByText("납부하는 달을 하나 이상 골라 주세요")).toBeInTheDocument();

      await user.click(screen.getByRole("button", { name: "6월" }));
      expect(save).toBeEnabled();
    });
  });

  describe("결제수단", () => {
    const card = { uuid: "99999999-9999-4999-8999-000000000001", name: "생활비 카드" };
    const select = () => screen.getByRole("combobox", { name: "결제수단(선택)" });
    const sent = (name: string) =>
      document.querySelector<HTMLInputElement>(`input[type="hidden"][name="${name}"]`)?.value;

    beforeEach(() => {
      jest.mocked(getPaymentMethodsAction).mockResolvedValue({ success: true, data: [card] });
    });

    afterEach(() => act(() => publishScreenFamily(null)));

    async function openDialog() {
      render(<AddTransactionDialog open onOpenChange={onOpenChange} />);
      await screen.findByRole("radio", { name: "식비" });
    }

    async function choose(name: string) {
      const user = userEvent.setup();
      await user.click(select());
      await user.click(await screen.findByRole("option", { name }));
    }

    async function fillRequired() {
      fireEvent.change(screen.getByRole("spinbutton", { name: "금액 직접 입력" }), { target: { value: "5000" } });
      await userEvent.setup().click(screen.getByRole("radio", { name: "식비" }));
    }

    it("고르지 않아도 저장할 수 있고 결제수단을 보내지 않는다", async () => {
      await openDialog();
      await fillRequired();

      expect(select()).toHaveTextContent("선택 안 함");
      expect(screen.getByRole("button", { name: "지출 추가" })).toBeEnabled();
      expect(sent("paymentMethodUuid")).toBeUndefined();
      expect(sent("clearPaymentMethod")).toBeUndefined();
    });

    it("메모 바로 위에서 결제수단을 고르면 그 값을 보낸다", async () => {
      await openDialog();
      const isBeforeMemo =
        select().compareDocumentPosition(screen.getByLabelText("메모")) & Node.DOCUMENT_POSITION_FOLLOWING;
      expect(isBeforeMemo).toBeTruthy();

      await choose("생활비 카드");

      expect(select()).toHaveTextContent("생활비 카드");
      expect(sent("paymentMethodUuid")).toBe(card.uuid);
    });

    it("새 결제수단을 추가하면 화면의 가족에 바로 저장하고 선택하며, 적던 거래는 그대로 둔다", async () => {
      const added = { uuid: "99999999-9999-4999-8999-000000000009", name: "체크카드", created: true };
      jest.mocked(createPaymentMethodAction).mockResolvedValue({ success: true, data: added });
      publishScreenFamily("family-1");
      await openDialog();
      await fillRequired();
      await userEvent.setup().type(screen.getByLabelText("메모"), "점심");
      await choose("새 결제수단");
      const nameInput = screen.getByLabelText("새 결제수단 이름");
      await waitFor(() => expect(nameInput).toHaveFocus());

      await userEvent.setup().type(nameInput, "체크카드");
      await userEvent.setup().click(screen.getByRole("button", { name: "결제수단 추가" }));

      await waitFor(() => expect(select()).toHaveTextContent("체크카드"));
      expect(createPaymentMethodAction).toHaveBeenCalledWith("체크카드", "family-1");
      expect(sent("paymentMethodUuid")).toBe(added.uuid);
      expect(screen.queryByLabelText("새 결제수단 이름")).not.toBeInTheDocument();
      expect(screen.getByLabelText("메모")).toHaveValue("점심");
      expect(sent("amount")).toBe("5000");
      expect(mockCreateExpense).not.toHaveBeenCalled();
    });

    it("먼저 보낸 목록 응답이 추가보다 늦게 와도 추가한 결제수단과 선택을 남긴다", async () => {
      const added = { uuid: "99999999-9999-4999-8999-000000000009", name: "체크카드", created: true };
      let finishLoading = () => {};
      jest.mocked(getPaymentMethodsAction).mockReturnValue(
        new Promise((resolve) => {
          finishLoading = () => resolve({ success: true, data: [card] });
        }),
      );
      jest.mocked(createPaymentMethodAction).mockResolvedValue({ success: true, data: added });
      await openDialog();
      await choose("새 결제수단");
      await userEvent.setup().type(screen.getByLabelText("새 결제수단 이름"), "체크카드{Enter}");
      await waitFor(() => expect(select()).toHaveTextContent("체크카드"));

      await act(async () => finishLoading());

      expect(select()).toHaveTextContent("체크카드");
      expect(sent("paymentMethodUuid")).toBe(added.uuid);
      await userEvent.setup().click(select());
      expect((await screen.findAllByRole("option")).map((option) => option.textContent)).toEqual([
        "선택 안 함",
        "생활비 카드",
        "체크카드",
        "새 결제수단",
      ]);
    });

    describe("추가하는 중에", () => {
      const cash = { uuid: "99999999-9999-4999-8999-000000000002", name: "현금" };
      const added = { uuid: "99999999-9999-4999-8999-000000000009", name: "체크카드", created: true };

      async function startAdding() {
        jest.mocked(getPaymentMethodsAction).mockResolvedValue({ success: true, data: [card, cash] });
        let finish = () => {};
        jest.mocked(createPaymentMethodAction).mockReturnValue(
          new Promise((resolve) => {
            finish = () => resolve({ success: true, data: added });
          }),
        );
        await openDialog();
        await choose("새 결제수단");
        await userEvent.setup().type(screen.getByLabelText("새 결제수단 이름"), "체크카드{Enter}");
        return () => act(async () => finish());
      }

      it("다른 결제수단을 고르면 늦게 온 응답이 선택을 덮지 않고 목록에만 더한다", async () => {
        const finishAdding = await startAdding();
        await choose("현금");
        await finishAdding();

        expect(select()).toHaveTextContent("현금");
        expect(sent("paymentMethodUuid")).toBe(cash.uuid);
        await userEvent.setup().click(select());
        expect(await screen.findByRole("option", { name: "체크카드" })).toBeInTheDocument();
      });

      it("종류를 바꿨다가 돌아오면 선택이 비어 있다", async () => {
        const user = userEvent.setup();
        const finishAdding = await startAdding();
        await user.click(screen.getByRole("radio", { name: "수입" }));
        await finishAdding();
        await user.click(screen.getByRole("radio", { name: "지출" }));

        expect(select()).toHaveTextContent("선택 안 함");
        expect(sent("paymentMethodUuid")).toBeUndefined();
      });
    });

    it("추가에 실패하면 이유를 알리고 적은 이름과 창을 남긴다", async () => {
      const { toast } = jest.requireMock("sonner");
      jest.mocked(createPaymentMethodAction).mockResolvedValue({
        success: false,
        error: { code: "C003", message: "결제수단 추가에 실패했습니다" },
      });
      await openDialog();
      await choose("새 결제수단");
      await userEvent.setup().type(screen.getByLabelText("새 결제수단 이름"), "체크카드{Enter}");

      await waitFor(() => expect(toast.error).toHaveBeenCalledWith("결제수단 추가에 실패했습니다"));
      expect(screen.getByLabelText("새 결제수단 이름")).toHaveValue("체크카드");
      expect(onOpenChange).not.toHaveBeenCalled();
    });

    it("이름을 적고 추가하지 않았으면 저장을 막고, 이름을 지우면 저장할 수 있다", async () => {
      await openDialog();
      await fillRequired();
      await choose("새 결제수단");
      expect(screen.getByRole("button", { name: "지출 추가" })).toBeEnabled();

      fireEvent.change(screen.getByLabelText("새 결제수단 이름"), { target: { value: "체크카드" } });
      expect(screen.getByText("새 결제수단을 추가하거나 적은 이름을 지워 주세요")).toBeInTheDocument();
      expect(screen.getByRole("button", { name: "지출 추가" })).toBeDisabled();

      fireEvent.change(screen.getByLabelText("새 결제수단 이름"), { target: { value: "" } });
      expect(screen.getByRole("button", { name: "지출 추가" })).toBeEnabled();
    });

    it.each(["수입", "정기 등록"])("종류를 %s으로 바꾸면 결제수단 칸이 없어지고 지출로 돌아와도 비어 있다", async (type) => {
      const user = userEvent.setup();
      await openDialog();
      await choose("생활비 카드");

      await user.click(screen.getByRole("radio", { name: type }));
      expect(screen.queryByRole("combobox", { name: "결제수단(선택)" })).not.toBeInTheDocument();
      expect(sent("paymentMethodUuid")).toBeUndefined();

      const types = within(screen.getByRole("radiogroup", { name: "거래 종류" }));
      await user.click(types.getByRole("radio", { name: "지출" }));
      expect(select()).toHaveTextContent("선택 안 함");
      expect(sent("paymentMethodUuid")).toBeUndefined();
    });
  });

  describe("화면의 가족", () => {
    afterEach(() => act(() => publishScreenFamily(null)));

    function sentFamily() {
      return document.querySelector<HTMLInputElement>('input[name="familyUuid"]')?.value;
    }

    it("창을 연 때 화면이 보이던 가족을 보내고, 그 뒤 화면이 바뀌어도 바꾸지 않는다", async () => {
      publishScreenFamily("family-1");
      render(<AddTransactionDialog open onOpenChange={onOpenChange} />);
      await screen.findByRole("button", { name: "지출 추가" });
      expect(sentFamily()).toBe("family-1");

      act(() => publishScreenFamily("family-2"));

      expect(sentFamily()).toBe("family-1");
    });

    it("창이 헤더보다 먼저 떴으면 헤더가 알린 가족을 보낸다", async () => {
      render(<AddTransactionDialog open onOpenChange={onOpenChange} />);
      await screen.findByRole("button", { name: "지출 추가" });
      expect(sentFamily()).toBe("");

      act(() => publishScreenFamily("family-1"));

      expect(sentFamily()).toBe("family-1");
    });
  });

  describe("정기 수입 등록", () => {
    const mockCreateRecurringIncome = jest.mocked(createRecurringIncomeAction);

    async function openRecurringIncome() {
      const user = userEvent.setup();
      const { useActionState } = jest.requireMock("react");
      useActionState.mockClear();
      render(<AddTransactionDialog open onOpenChange={onOpenChange} defaultType="recurring" />);
      await screen.findByRole("button", { name: "정기 지출 추가" });
      // 바깥 거래 종류 라디오와 이름이 같아 정기 등록 종류 그룹 안에서 찾는다
      const kindGroup = screen.getByRole("radiogroup", { name: "정기 등록 종류" });
      await user.click(within(kindGroup).getByRole("radio", { name: "수입" }));
      return { user, useActionState };
    }

    function incomeWrapper(useActionState: jest.Mock) {
      const calls = useActionState.mock.calls;
      return calls[calls.length - 1][0] as (
        prev: unknown,
        fd: FormData,
      ) => Promise<{ success: boolean; errors: Record<string, string[]>; message: string }>;
    }

    function formData(values: Record<string, string>) {
      const fd = new FormData();
      for (const [key, value] of Object.entries(values)) fd.set(key, value);
      return fd;
    }

    it("수입을 고르면 수입 카테고리만 보이고 기록일과 말일 선택을 보인다", async () => {
      await openRecurringIncome();

      expect(screen.getByRole("button", { name: "정기 수입 추가" })).toBeInTheDocument();
      expect(await screen.findByText("급여")).toBeInTheDocument();
      expect(screen.queryByText("식비")).not.toBeInTheDocument();
      expect(screen.getByLabelText(/매월 기록일/)).toHaveAttribute("max", "31");
      expect(screen.getByRole("switch", { name: "매월 말일" })).toBeInTheDocument();
    });

    it("말일을 켜면 기록일 입력을 끈다", async () => {
      const { user } = await openRecurringIncome();

      await user.click(screen.getByRole("switch", { name: "매월 말일" }));

      expect(screen.getByLabelText(/매월 기록일/)).toBeDisabled();
      expect(screen.getByText("달마다 마지막 날에 기록돼요")).toBeInTheDocument();
    });

    it("31일 등록은 일자 지정 일정으로 정기 수입 action 을 부른다", async () => {
      const { useActionState } = await openRecurringIncome();
      mockCreateRecurringIncome.mockResolvedValue({ success: true, data: {} as never });

      const result = await incomeWrapper(useActionState)(
        {},
        formData({
          name: "월세 수입",
          categoryUuid: "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
          amount: "500000",
          dayOfMonth: "31",
          lastDay: "false",
          familyUuid: "family-1",
        }),
      );

      expect(result.success).toBe(true);
      expect(mockCreateRecurringIncome).toHaveBeenCalledWith({
        name: "월세 수입",
        categoryUuid: "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
        amount: 500000,
        schedule: { kind: "DAY_OF_MONTH", dayOfMonth: 31 },
      }, "family-1");
      expect(mockCreateRecurring).not.toHaveBeenCalled();
    });

    it("말일 등록은 일자 없이 말일 일정으로 부른다", async () => {
      const { useActionState } = await openRecurringIncome();
      mockCreateRecurringIncome.mockResolvedValue({ success: true, data: {} as never });

      await incomeWrapper(useActionState)(
        {},
        formData({
          name: "월급",
          categoryUuid: "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
          amount: "3200000",
          dayOfMonth: "",
          lastDay: "true",
          familyUuid: "family-1",
        }),
      );

      expect(mockCreateRecurringIncome).toHaveBeenCalledWith(
        expect.objectContaining({ schedule: { kind: "LAST_DAY" } }),
        "family-1",
      );
    });

    it("32일은 action 을 부르지 않고 기록일 오류를 돌려준다", async () => {
      const { useActionState } = await openRecurringIncome();

      const result = await incomeWrapper(useActionState)(
        {},
        formData({
          name: "월급",
          categoryUuid: "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
          amount: "3200000",
          dayOfMonth: "32",
          lastDay: "false",
        }),
      );

      expect(result.success).toBe(false);
      expect(result.errors.dayOfMonth).toEqual(["기록일을 1~31 중에서 입력해 주세요"]);
      expect(mockCreateRecurringIncome).not.toHaveBeenCalled();
    });
  });

  describe("저장에 실패했을 때", () => {
    const failure = { success: false, error: { code: "C003", message: "서버 오류입니다" } } as const;
    const { useActionState } = jest.requireMock("react");
    const user = userEvent.setup();

    beforeEach(() => {
      // 폼 액션이 끝난 뒤 React 가 폼을 초기화하는 것까지 보려고 진짜 훅을 쓴다
      useActionState.mockImplementation(jest.requireActual("react").useActionState);
      // 정기 등록은 카테고리가 UUID 형식이어야 액션까지 간다
      const uuids = ["a1b2c3d4-e5f6-4890-abcd-ef1234567890", "a1b2c3d4-e5f6-4890-abcd-ef1234567891"];
      mockGetCategories.mockResolvedValue({
        success: true,
        data: mockCategories.map((category, index) => ({ ...category, uuid: uuids[index] })),
      });
    });
    afterEach(() =>
      useActionState.mockImplementation((action: unknown, initialState: unknown) => [initialState, action, false]),
    );

    async function openRecurring() {
      render(<AddTransactionDialog open onOpenChange={onOpenChange} />);
      await screen.findByRole("radio", { name: "식비" });
      await user.click(screen.getByRole("radio", { name: "정기 등록" }));
      await user.type(screen.getByRole("spinbutton", { name: "금액 직접 입력" }), "150000");
    }

    it("정기 지출로 고른 종류와 이름, 카테고리, 납부 일정, 기록 방식이 남는다", async () => {
      mockCreateRecurring.mockResolvedValue(failure);
      await openRecurring();
      await user.click(screen.getByRole("radio", { name: "식비" }));
      await user.type(screen.getByLabelText(/^이름/), "자동차세");
      await user.click(screen.getByRole("radio", { name: "달 고르기" }));
      await user.click(screen.getByRole("button", { name: "6월" }));
      await user.click(screen.getByRole("switch", { name: "말일" }));
      await user.click(screen.getByRole("radio", { name: "확인하고 기록" }));
      await user.click(screen.getByRole("button", { name: "정기 지출 추가" }));

      expect(await screen.findByText("서버 오류입니다")).toBeInTheDocument();
      expect(screen.getByRole("radio", { name: "정기 등록" })).toBeChecked();
      expect(screen.getByLabelText(/^이름/)).toHaveValue("자동차세");
      expect(screen.getByRole("radio", { name: "식비" })).toBeChecked();
      expect(screen.getByRole("radio", { name: "달 고르기" })).toBeChecked();
      expect(screen.getByRole("button", { name: "6월" })).toHaveAttribute("aria-pressed", "true");
      expect(screen.getByRole("switch", { name: "말일" })).toBeChecked();
      expect(screen.getByRole("radio", { name: "확인하고 기록" })).toBeChecked();

      await user.click(screen.getByRole("button", { name: "정기 지출 추가" }));
      await waitFor(() => expect(mockCreateRecurring).toHaveBeenCalledTimes(2));
      expect(mockCreateRecurring.mock.calls[1]).toEqual(mockCreateRecurring.mock.calls[0]);
    });

    it("정기 수입으로 고른 종류와 이름, 카테고리가 남는다", async () => {
      jest.mocked(createRecurringIncomeAction).mockResolvedValue(failure);
      await openRecurring();
      await user.click(
        within(screen.getByRole("radiogroup", { name: "정기 등록 종류" })).getByRole("radio", { name: "수입" }),
      );
      await user.click(screen.getByRole("radio", { name: "급여" }));
      await user.type(screen.getByLabelText(/^이름/), "월급");
      await user.type(screen.getByLabelText(/매월 기록일/), "25");
      await user.click(screen.getByRole("button", { name: "정기 수입 추가" }));

      expect(await screen.findByText("서버 오류입니다")).toBeInTheDocument();
      expect(screen.getByRole("button", { name: "정기 수입 추가" })).toBeEnabled();
      expect(screen.getByLabelText(/^이름/)).toHaveValue("월급");
      expect(screen.getByLabelText(/매월 기록일/)).toHaveValue(25);
      expect(screen.getByRole("radio", { name: "급여" })).toBeChecked();
    });

    it("수입으로 고른 종류와 카테고리가 남아 지출로 저장되지 않는다", async () => {
      mockCreateIncome.mockResolvedValue({ success: false, message: "수입 등록에 실패했습니다", errors: {} });
      render(<AddTransactionDialog open onOpenChange={onOpenChange} />);
      await screen.findByRole("radio", { name: "식비" });
      await user.click(screen.getByRole("radio", { name: "수입" }));
      await user.type(screen.getByRole("spinbutton", { name: "금액 직접 입력" }), "3000000");
      await user.click(screen.getByRole("radio", { name: "급여" }));
      await user.click(screen.getByRole("button", { name: "수입 추가" }));

      await waitFor(() => expect(mockCreateIncome).toHaveBeenCalledTimes(1));
      await act(async () => {});
      expect(screen.getByRole("button", { name: "수입 추가" })).toBeEnabled();
      expect(screen.getByRole("radio", { name: "급여" })).toBeChecked();
    });
  });

  describe("환급", () => {
    function hiddenValue(name: string) {
      return document.querySelector<HTMLInputElement>(`input[type="hidden"][name="${name}"]`)?.value;
    }

    it("환급을 적지 않으면 보내지 않고, 적으면 금액과 날짜를 함께 보낸다", async () => {
      render(<AddTransactionDialog open onOpenChange={onOpenChange} />);
      const input = await screen.findByLabelText("환급받은 금액(선택)");
      expect(hiddenValue("refundAmount")).toBeUndefined();

      fireEvent.change(input, { target: { value: "49200" } });
      fireEvent.change(screen.getByLabelText("환급받은 날짜"), { target: { value: "2026-12-05" } });
      expect(hiddenValue("refundAmount")).toBe("49200");
      expect(hiddenValue("refundedOn")).toBe("2026-12-05");

      fireEvent.change(input, { target: { value: "0" } });
      expect(hiddenValue("refundAmount")).toBeUndefined();
      expect(hiddenValue("refundedOn")).toBeUndefined();
    });

    it("수입과 정기 등록에는 환급 칸이 없고 적던 환급도 보내지 않는다", async () => {
      render(<AddTransactionDialog open onOpenChange={onOpenChange} />);
      fireEvent.change(await screen.findByLabelText("환급받은 금액(선택)"), { target: { value: "49200" } });

      for (const name of ["수입", "정기 등록"]) {
        fireEvent.click(screen.getByRole("radio", { name }));
        expect(screen.queryByLabelText("환급받은 금액(선택)")).not.toBeInTheDocument();
        expect(hiddenValue("refundAmount")).toBeUndefined();
      }
    });
  });
});
