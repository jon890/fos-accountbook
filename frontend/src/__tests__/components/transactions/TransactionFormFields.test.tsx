import { fireEvent, render, screen } from "@testing-library/react";
import { useState } from "react";
import { TransactionFormFields } from "@/components/transactions/forms/TransactionFormFields";
import { useRecurringExpenseSchedule } from "@/hooks/useRecurringExpenseSchedule";
import type { CategoryResponse } from "@/types/category";

jest.mock("@/hooks/useMediaQuery", () => ({ useMediaQuery: () => true }));

// Radix 라디오가 부르지만 jsdom 에 없는 클래스
global.ResizeObserver = class {
  observe() {}
  unobserve() {}
  disconnect() {}
};

const categories: CategoryResponse[] = [
  {
    uuid: "normal",
    familyUuid: "family-1",
    type: "EXPENSE",
    name: "식비",
    icon: "🍚",
    excludeFromBudget: false,
    createdAt: "2026-10-01T00:00:00Z",
    updatedAt: "2026-10-01T00:00:00Z",
  },
  {
    uuid: "excluded",
    familyUuid: "family-1",
    type: "EXPENSE",
    name: "비상금",
    icon: "💰",
    excludeFromBudget: true,
    createdAt: "2026-10-01T00:00:00Z",
    updatedAt: "2026-10-01T00:00:00Z",
  },
  {
    uuid: "income-category",
    familyUuid: "family-1",
    type: "INCOME",
    name: "급여",
    icon: "💵",
    createdAt: "2026-10-01T00:00:00Z",
    updatedAt: "2026-10-01T00:00:00Z",
  },
];

function renderFields(
  type: "expense" | "income" | "recurring",
  categoryUuid = "normal",
  excludeFromBudget = false,
) {
  return render(
    <TransactionFormFields
      type={type}
      categories={categories}
      amount={1000}
      onAmountChange={() => {}}
      categoryUuid={categoryUuid}
      onCategoryChange={() => {}}
      description=""
      onDescriptionChange={() => {}}
      excludeFromBudget={excludeFromBudget}
      onExcludeFromBudgetChange={() => {}}
      date="2026-10-01"
      onDateChange={() => {}}
      isLoadingCategories={false}
    />,
  );
}

describe("TransactionFormFields", () => {
  beforeEach(() => {
    jest.useFakeTimers();
    jest.setSystemTime(new Date("2026-10-02T12:00:00+09:00"));
  });

  afterEach(() => {
    jest.useRealTimers();
  });

  it("수입 등록에는 수입 카테고리만 표시한다", () => {
    renderFields("income");

    expect(screen.getByRole("radio", { name: "급여" })).toBeInTheDocument();
    expect(screen.queryByRole("radio", { name: "식비" })).not.toBeInTheDocument();
    expect(screen.queryByRole("radio", { name: "비상금 예산 제외" })).not.toBeInTheDocument();
  });

  it.each(["expense", "recurring"] as const)("%s 등록에는 지출 카테고리만 표시한다", (type) => {
    renderFields(type);

    expect(screen.getByRole("radio", { name: "식비" })).toBeInTheDocument();
    expect(screen.queryByRole("radio", { name: "급여" })).not.toBeInTheDocument();
  });

  it("지출일 때만 예산 제외 스위치를 렌더링한다", () => {
    const { rerender } = renderFields("expense");
    expect(screen.getByRole("switch", { name: "예산에서 제외" })).toBeInTheDocument();

    rerender(
      <TransactionFormFields
        type="income"
        categories={categories}
        amount={1000}
        onAmountChange={() => {}}
        categoryUuid="income-category"
        onCategoryChange={() => {}}
        description=""
        onDescriptionChange={() => {}}
        date="2026-10-01"
        onDateChange={() => {}}
        isLoadingCategories={false}
      />,
    );

    expect(screen.queryByRole("switch", { name: "예산에서 제외" })).not.toBeInTheDocument();
  });

  it("예산 제외 카테고리는 스위치를 켜고 잠근다", () => {
    renderFields("expense", "excluded");

    expect(screen.getByRole("switch", { name: "예산에서 제외" })).toBeChecked();
    expect(screen.getByRole("switch", { name: "예산에서 제외" })).toBeDisabled();
    expect(screen.getByText("이 카테고리는 예산에서 제외돼요")).toBeInTheDocument();
  });

  it("카테고리 잠금 중에도 지출 자체의 제외 값을 그대로 보낸다", () => {
    const { container } = renderFields("expense", "excluded", true);
    const hidden = container.querySelector<HTMLInputElement>('input[name="excludeFromBudget"]');

    expect(hidden?.value).toBe("true");
  });

  it("카테고리를 바꾸면 이전 사용자의 스위치 값을 유지한다", () => {
    function ControlledFields() {
      const [categoryUuid, setCategoryUuid] = useState<string | null>("excluded");
      const [excludeFromBudget, setExcludeFromBudget] = useState(true);

      return (
        <TransactionFormFields
          type="expense"
          categories={categories}
          amount={1000}
          onAmountChange={() => {}}
          categoryUuid={categoryUuid}
          onCategoryChange={setCategoryUuid}
          description=""
          onDescriptionChange={() => {}}
          excludeFromBudget={excludeFromBudget}
          onExcludeFromBudgetChange={setExcludeFromBudget}
          date="2026-10-01"
          onDateChange={() => {}}
          isLoadingCategories={false}
        />
      );
    }

    render(<ControlledFields />);

    fireEvent.click(screen.getByRole("radio", { name: "식비" }));

    const switchButton = screen.getByRole("switch", { name: "예산에서 제외" });
    expect(switchButton).toBeEnabled();
    expect(switchButton).toBeChecked();
  });

  it("어제를 누르면 로컬 달력 기준 하루 전 날짜를 전달한다", () => {
    const onDateChange = jest.fn();
    render(
      <TransactionFormFields
        type="expense"
        categories={categories}
        amount={1000}
        onAmountChange={() => {}}
        categoryUuid="normal"
        onCategoryChange={() => {}}
        description=""
        onDescriptionChange={() => {}}
        date="2026-10-02"
        onDateChange={onDateChange}
        isLoadingCategories={false}
      />,
    );

    fireEvent.click(screen.getByRole("button", { name: "어제" }));

    expect(onDateChange).toHaveBeenCalledWith("2026-10-01");
  });

  describe("정기 지출의 납부 일정", () => {
    type Initial = Parameters<typeof useRecurringExpenseSchedule>[0];

    function RecurringExpenseFields({ initial }: { initial?: Initial }) {
      const schedule = useRecurringExpenseSchedule(initial);
      return (
        <TransactionFormFields
          type="recurring"
          categories={categories}
          amount={1000}
          onAmountChange={() => {}}
          categoryUuid="normal"
          onCategoryChange={() => {}}
          description=""
          onDescriptionChange={() => {}}
          name="자동차세"
          expenseSchedule={schedule}
          submitChangedScheduleOnly={initial !== undefined}
          isLoadingCategories={false}
        />
      );
    }

    /** 폼에 실리는 일정 값. 싣지 않은 값은 undefined 다 */
    function sent() {
      const value = (name: string) => {
        const input = document.querySelector<HTMLInputElement>(`input[name="${name}"]`);
        return input && !input.disabled ? input.value : undefined;
      };
      return {
        dayOfMonth: value("dayOfMonth"),
        lastDay: value("lastDay"),
        payMonths: value("payMonths"),
        recordMode: value("recordMode"),
      };
    }

    const month = (name: string) => screen.getByRole("button", { name });

    it("등록은 매달, 자동 기록으로 시작한다", () => {
      render(<RecurringExpenseFields />);

      expect(screen.getByRole("radio", { name: "매달" })).toBeChecked();
      expect(screen.getByRole("radio", { name: "자동 기록" })).toBeChecked();
      expect(screen.queryByRole("group", { name: "납부하는 달" })).not.toBeInTheDocument();
      expect(sent()).toMatchObject({ payMonths: "1,2,3,4,5,6,7,8,9,10,11,12", recordMode: "AUTO" });
    });

    it("달 고르기에서 누른 순서와 관계없이 고른 달만 오름차순으로 싣는다", () => {
      render(<RecurringExpenseFields />);

      fireEvent.click(screen.getByRole("radio", { name: "달 고르기" }));
      expect(sent().payMonths).toBe("");
      fireEvent.click(month("12월"));
      fireEvent.click(month("6월"));
      fireEvent.click(month("3월"));
      fireEvent.click(month("3월"));

      expect(month("6월")).toHaveAttribute("aria-pressed", "true");
      expect(month("3월")).toHaveAttribute("aria-pressed", "false");
      expect(sent().payMonths).toBe("6,12");
    });

    it("매달로 바꿨다가 달 고르기로 돌아오면 고른 달이 남아 있다", () => {
      render(<RecurringExpenseFields />);

      fireEvent.click(screen.getByRole("radio", { name: "달 고르기" }));
      fireEvent.click(month("6월"));
      fireEvent.click(screen.getByRole("radio", { name: "매달" }));
      fireEvent.click(screen.getByRole("radio", { name: "달 고르기" }));

      expect(sent().payMonths).toBe("6");
    });

    it("납부일은 31일까지 받고, 말일을 켜면 날짜를 싣지 않는다", () => {
      render(<RecurringExpenseFields />);
      const day = screen.getByLabelText("납부일 *");

      expect(day).toHaveAttribute("max", "31");
      fireEvent.change(day, { target: { value: "31" } });
      expect(sent()).toMatchObject({ dayOfMonth: "31", lastDay: "false" });

      fireEvent.click(screen.getByRole("switch", { name: "말일" }));
      expect(sent()).toMatchObject({ dayOfMonth: undefined, lastDay: "true" });
    });

    it("납부일을 지우면 빈 값을 유지한다", () => {
      render(<RecurringExpenseFields />);
      const day = screen.getByLabelText("납부일 *");

      fireEvent.change(day, { target: { value: "15" } });
      fireEvent.change(day, { target: { value: "" } });

      expect(day).toHaveValue(null);
      expect(sent().dayOfMonth).toBe("");
    });

    it("확인하고 기록을 고르면 언제 어디서 확인하는지 알린다", () => {
      render(<RecurringExpenseFields />);

      fireEvent.click(screen.getByRole("radio", { name: "확인하고 기록" }));

      expect(sent().recordMode).toBe("CONFIRM");
      expect(screen.getByText(/납부일 7일 전부터 정기 등록 화면에서/)).toBeInTheDocument();
    });

    const lastDayOfJuneAndDecember = {
      dayOfMonth: 31,
      lastDay: true,
      payMonths: [6, 12],
      recordMode: "CONFIRM" as const,
    };

    it("말일 설정을 고치면 날짜 칸은 비어 있고, 바꾸지 않은 일정은 싣지 않는다", () => {
      render(<RecurringExpenseFields initial={lastDayOfJuneAndDecember} />);

      expect(screen.getByLabelText("납부일 *")).toHaveValue(null);
      expect(month("12월")).toHaveAttribute("aria-pressed", "true");
      expect(sent()).toEqual({
        dayOfMonth: undefined,
        lastDay: undefined,
        payMonths: undefined,
        recordMode: undefined,
      });
    });

    it("수정은 바꾼 값만 싣고, 되돌리면 다시 싣지 않는다", () => {
      render(<RecurringExpenseFields initial={lastDayOfJuneAndDecember} />);

      fireEvent.click(month("3월"));
      expect(sent()).toMatchObject({ payMonths: "3,6,12", recordMode: undefined, lastDay: undefined });
      fireEvent.click(month("3월"));
      expect(sent().payMonths).toBeUndefined();

      // 말일을 풀고 31일을 고르면 응답의 dayOfMonth 와 숫자가 같아도 바뀐 것이다
      fireEvent.click(screen.getByRole("switch", { name: "말일" }));
      fireEvent.change(screen.getByLabelText("납부일 *"), { target: { value: "31" } });
      expect(sent()).toMatchObject({ dayOfMonth: "31", lastDay: "false" });
    });
  });

  it("정기 수입은 수입 카테고리만 보이고 말일을 켜면 기록일 입력을 끈다", () => {
    function RecurringIncomeFields() {
      const [lastDay, setLastDay] = useState(false);
      return (
        <TransactionFormFields
          type="recurring"
          recurringKind="income"
          categories={categories}
          amount={1000}
          onAmountChange={() => {}}
          categoryUuid={null}
          onCategoryChange={() => {}}
          description=""
          onDescriptionChange={() => {}}
          name="월급"
          dayOfMonth={31}
          lastDay={lastDay}
          onLastDayChange={setLastDay}
          isLoadingCategories={false}
        />
      );
    }
    render(<RecurringIncomeFields />);

    expect(screen.getByText("급여")).toBeInTheDocument();
    expect(screen.queryByText("식비")).not.toBeInTheDocument();
    const day = screen.getByLabelText(/매월 기록일/);
    expect(day).toHaveValue(31);
    expect(day).toBeEnabled();

    fireEvent.click(screen.getByRole("switch", { name: "매월 말일" }));

    expect(screen.getByLabelText(/매월 기록일/)).toBeDisabled();
    expect(document.querySelector('input[name="lastDay"]')).toHaveValue("true");
  });
});
