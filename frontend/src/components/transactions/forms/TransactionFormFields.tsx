"use client";

import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Button } from "@/components/ui/button";
import { AmountInput } from "@/components/expenses/forms/AmountInput";
import { CategoryGrid } from "@/components/expenses/forms/CategoryGrid";
import { PaymentMethodFormFields } from "@/components/transactions/forms/PaymentMethodFormFields";
import { PayDayFields } from "@/components/transactions/forms/PayDayFields";
import { RecurringExpenseScheduleFormFields } from "@/components/transactions/forms/RecurringExpenseScheduleFormFields";
import { RefundFormFields } from "@/components/transactions/forms/RefundFormFields";
import { toLocalDateInput } from "@/lib/utils/format";
import { Switch } from "@/components/ui/switch";
import type { CategoryResponse } from "@/types/category";
import type { TransactionType } from "@/types/transaction";
import type { FocusEvent } from "react";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import type { PaymentMethodField } from "@/hooks/usePaymentMethodField";
import type { RecurringExpenseScheduleFields } from "@/hooks/useRecurringExpenseSchedule";
import type { RefundFields } from "@/hooks/useRefundFields";

interface TransactionFormFieldsProps {
  type: TransactionType;
  categories: CategoryResponse[];
  // 공용
  amount: number;
  onAmountChange: (n: number) => void;
  categoryUuid: string | null;
  onCategoryChange: (uuid: string | null) => void;
  description: string;
  onDescriptionChange: (s: string) => void;
  excludeFromBudget?: boolean;
  onExcludeFromBudgetChange?: (value: boolean) => void;
  // expense/income 만
  date?: string;
  onDateChange?: (s: string) => void;
  // 고치지 않은 날짜를 보내면 거래 시각이 0시로 바뀐다. 수정 창은 바꾼 경우에만 보낸다
  submitDate?: boolean;
  // expense 만
  refund?: RefundFields;
  paymentMethod?: PaymentMethodField;
  // recurring 만
  name?: string;
  onNameChange?: (s: string) => void;
  // 정기 등록의 종류. 수입이면 수입 카테고리를 보인다
  recurringKind?: "expense" | "income";
  // 정기 수입의 1~31일·말일 일정
  dayOfMonth?: number;
  onDayOfMonthChange?: (n: number | undefined) => void;
  lastDay?: boolean;
  onLastDayChange?: (value: boolean) => void;
  // 정기 지출의 납부하는 달, 납부일, 기록 방식. 수정 창은 바꾼 값만 보낸다
  expenseSchedule?: RecurringExpenseScheduleFields;
  submitChangedScheduleOnly?: boolean;
  // 공통
  isLoadingCategories: boolean;
  errors?: Record<string, string[] | undefined>;
}

export function TransactionFormFields({
  type,
  categories,
  amount,
  onAmountChange,
  categoryUuid,
  onCategoryChange,
  description,
  onDescriptionChange,
  excludeFromBudget = false,
  onExcludeFromBudgetChange,
  date,
  onDateChange,
  submitDate = true,
  refund,
  paymentMethod,
  name,
  onNameChange,
  dayOfMonth,
  onDayOfMonthChange,
  recurringKind = "expense",
  lastDay = false,
  onLastDayChange,
  expenseSchedule,
  submitChangedScheduleOnly = false,
  isLoadingCategories,
  errors,
}: TransactionFormFieldsProps) {
  const isRecurring = type === "recurring";
  const isRecurringIncome = isRecurring && recurringKind === "income";
  const isExpense = type === "expense";
  const selectedCategory = categories.find((category) => category.uuid === categoryUuid);
  const isCategoryExcluded = selectedCategory?.excludeFromBudget === true;
  const isDesktop = useMediaQuery("(min-width: 768px)");
  const categoryType = type === "income" || isRecurringIncome ? "INCOME" : "EXPENSE";
  const filteredCategories = categories.filter(
    (category) => category.type === categoryType,
  );
  const today = toLocalDateInput();
  const yesterdayDate = new Date();
  yesterdayDate.setDate(yesterdayDate.getDate() - 1);
  const yesterday = toLocalDateInput(yesterdayDate);

  function handleFocus(event: FocusEvent<HTMLDivElement>) {
    if (!isDesktop && event.target instanceof HTMLInputElement) {
      event.target.scrollIntoView({ block: "center" });
    }
  }

  return (
    <div className="space-y-5" onFocus={handleFocus}>
      {/* 금액 (공용) */}
      <div className="space-y-2">
        <Label htmlFor="amount">금액 *</Label>
        <AmountInput
          id="amount"
          type={isRecurringIncome ? "income" : type}
          value={amount}
          onChange={onAmountChange}
        />
        <input type="hidden" name="amount" value={amount} />
        {errors?.amount && <p className="text-sm text-expense">{errors.amount[0]}</p>}
      </div>

      {isExpense && refund && <RefundFormFields refund={refund} errors={errors} />}

      {/* 카테고리 (공용) */}
      <div className="space-y-2">
        <Label>카테고리 *</Label>
        {isLoadingCategories ? (
          <div className="h-20 flex items-center justify-center text-sm text-fg-muted">
            카테고리를 불러오는 중...
          </div>
        ) : (
          <CategoryGrid
            categories={filteredCategories}
            selectedUuid={categoryUuid}
            onSelect={onCategoryChange}
          />
        )}
        {/* expense/income → categoryId, recurring → categoryUuid (각 action 스키마에 맞춤) */}
        {isRecurring ? (
          <input type="hidden" name="categoryUuid" value={categoryUuid ?? ""} />
        ) : (
          <input type="hidden" name="categoryId" value={categoryUuid ?? ""} />
        )}
        {errors?.categoryId && <p className="text-sm text-expense">{errors.categoryId[0]}</p>}
        {errors?.categoryUuid && <p className="text-sm text-expense">{errors.categoryUuid[0]}</p>}
      </div>

      {isExpense && (
        <div className="space-y-1">
          <div className="flex min-h-11 items-center justify-between gap-4">
            <Label htmlFor="excludeFromBudget">예산에서 제외</Label>
            <Switch
              id="excludeFromBudget"
              checked={isCategoryExcluded || excludeFromBudget}
              disabled={isCategoryExcluded}
              onClick={() => onExcludeFromBudgetChange?.(!excludeFromBudget)}
            />
          </div>
          <input
            type="hidden"
            name="excludeFromBudget"
            value={String(excludeFromBudget)}
          />
          {isCategoryExcluded && <p className="text-xs text-fg-subtle">이 카테고리는 예산에서 제외돼요</p>}
        </div>
      )}

      {/* 정기 수입: 이름 + 매월 기록일(1~31) 또는 말일 */}
      {isRecurringIncome && (
        <>
          <div className="space-y-2">
            <Label htmlFor="name">이름 *</Label>
            <Input
              id="name"
              name="name"
              placeholder="예: 월급, 월세 수입"
              value={name ?? ""}
              onChange={(e) => onNameChange?.(e.target.value)}
              required
            />
            {errors?.name && <p className="text-sm text-expense">{errors.name[0]}</p>}
          </div>

          <div className="space-y-2">
            <PayDayFields
              label="매월 기록일"
              lastDayLabel="매월 말일"
              placeholder="25"
              dayOfMonth={dayOfMonth}
              onDayOfMonthChange={onDayOfMonthChange}
              lastDay={lastDay}
              onLastDayChange={onLastDayChange}
            />
            <p className="text-xs text-fg-subtle">
              {lastDay
                ? "달마다 마지막 날에 기록돼요"
                : "1~31일 중에서 고르고, 없는 날짜는 그달 말일에 기록돼요"}
            </p>
            <p className="text-xs text-fg-subtle">저장한 다음 날부터 자동으로 기록돼요</p>
            {errors?.dayOfMonth && <p className="text-sm text-expense">{errors.dayOfMonth[0]}</p>}
            {errors?.schedule && <p className="text-sm text-expense">{errors.schedule[0]}</p>}
          </div>
        </>
      )}

      {/* 정기 지출: 이름 + 납부하는 달, 납부일, 기록 방식 */}
      {isRecurring && !isRecurringIncome && expenseSchedule && (
        <>
          <div className="space-y-2">
            <Label htmlFor="name">이름 *</Label>
            <Input
              id="name"
              name="name"
              placeholder="예: 월세, 자동차세"
              value={name ?? ""}
              onChange={(e) => onNameChange?.(e.target.value)}
              required
            />
            {errors?.name && <p className="text-sm text-expense">{errors.name[0]}</p>}
          </div>

          <RecurringExpenseScheduleFormFields
            schedule={expenseSchedule}
            submitChangedOnly={submitChangedScheduleOnly}
            errors={errors}
          />
        </>
      )}

      {/* expense/income 전용: 날짜 */}
      {!isRecurring && (
        <div className="space-y-2">
          <Label htmlFor="date">날짜 *</Label>
          <Input
            id="date"
            name={submitDate ? "date" : undefined}
            type="date"
            value={date ?? ""}
            onChange={(e) => onDateChange?.(e.target.value)}
            required
          />
          <div className="flex gap-2">
            <Button
              type="button"
              variant="outline"
              aria-pressed={date === today}
              className="min-h-11 flex-1 aria-pressed:border-fg aria-pressed:bg-bg-muted"
              onClick={() => onDateChange?.(today)}
            >
              오늘
            </Button>
            <Button
              type="button"
              variant="outline"
              aria-pressed={date === yesterday}
              className="min-h-11 flex-1 aria-pressed:border-fg aria-pressed:bg-bg-muted"
              onClick={() => onDateChange?.(yesterday)}
            >
              어제
            </Button>
          </div>
          {errors?.date && <p className="text-sm text-expense">{errors.date[0]}</p>}
        </div>
      )}

      {isExpense && paymentMethod && (
        <PaymentMethodFormFields paymentMethod={paymentMethod} errors={errors} />
      )}

      {/* 메모 — recurring 에서는 숨김 (createRecurringExpenseSchema 에 description 없음) */}
      {!isRecurring && (
        <div className="space-y-2">
          <Label htmlFor="description">메모</Label>
          <Input
            id="description"
            name="description"
            placeholder="간단한 메모 (선택사항)"
            value={description}
            onChange={(e) => onDescriptionChange(e.target.value)}
          />
          {errors?.description && <p className="text-sm text-expense">{errors.description[0]}</p>}
        </div>
      )}
    </div>
  );
}
