"use client";

import { getFamilyCategoriesAction } from "@/actions/category/get-categories-action";
import { createExpenseAction } from "@/actions/expense/create-expense-action";
import { createIncomeAction } from "@/actions/income/create-income-action";
import { createRecurringExpenseAction } from "@/actions/recurring-expense";
import { createRecurringIncomeAction } from "@/actions/recurring-income";
import { RadioGroup, RadioGroupItem } from "@/components/ui/radio-group";
import { cn } from "@/lib/client/utils";
import { getMissingField, MISSING_FIELD_MESSAGE } from "@/lib/client/transaction-form-readiness";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import {
  Sheet,
  SheetContent,
  SheetHeader,
  SheetTitle,
} from "@/components/ui/sheet";
import { SubmitButton } from "@/components/ui/submit-button";
import { useFamilyAtOpen } from "@/components/families/screen-family";
import {
  closeOnFamilyMismatch,
  toRecurringFailure,
} from "@/components/transactions/dialogs/family-mismatch";
import { parseRecurringExpenseForm } from "@/components/transactions/dialogs/recurring-expense-form";
import { DETACHED_FORM } from "@/components/transactions/forms/detached-form";
import { TransactionFormFields } from "@/components/transactions/forms/TransactionFormFields";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { useDialogBusy, useReportBusy } from "@/hooks/useDialogBusy";
import { usePaymentMethodField } from "@/hooks/usePaymentMethodField";
import { useRecurringExpenseSchedule } from "@/hooks/useRecurringExpenseSchedule";
import { useRefundFields } from "@/hooks/useRefundFields";
import { useTransactionSheetViewport } from "@/hooks/useTransactionSheetViewport";
import { toLocalDateInput } from "@/lib/utils/format";
import type { WithErrorCode } from "@/actions/_form-state";
import type { CreateExpenseFormState } from "@/types/expense";
import type { CreateIncomeFormState } from "@/types/income";
import type { CategoryResponse } from "@/types/category";
import type { TransactionType } from "@/types/transaction";
import { recurringExpenseSchema } from "@/lib/schemas/recurring-expense";
import { recurringIncomeSchema } from "@/lib/schemas/recurring-income";
import { TrendingDown, TrendingUp, Repeat } from "lucide-react";
import { useActionState, useEffect, useState } from "react";
import { toast } from "sonner";

interface AddTransactionDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  defaultType?: TransactionType;
  defaultDate?: string;
}

// recurring action 시그니처 비호환 처리용 공용 FormState
type FormState = WithErrorCode<{
  success: boolean;
  errors: Record<string, string[]>;
  message: string;
}>;

const initialExpenseState: WithErrorCode<CreateExpenseFormState> = {
  message: "",
  errors: {},
  success: false,
};
const initialIncomeState: WithErrorCode<CreateIncomeFormState> = {
  message: "",
  errors: {},
  success: false,
};
const initialFormState: FormState = { success: false, errors: {}, message: "" };

// createRecurringExpenseAction(data: unknown) → ActionResult 를
// useActionState 호환 (prevState, FormData) → FormState 로 변환하는 wrapper.
// 검증 schema 는 server action 과 공용 (recurringExpenseSchema) — 즉시 피드백 + 시그니처 변환 목적
async function createRecurringWrapper(
  _prev: FormState,
  fd: FormData,
): Promise<FormState> {
  const parsed = parseRecurringExpenseForm(fd, recurringExpenseSchema);
  if (!parsed.success) {
    return { success: false, errors: parsed.errors, message: "" };
  }
  const result = await createRecurringExpenseAction(
    parsed.data,
    String(fd.get("familyUuid") ?? ""),
  );
  return result.success
    ? { success: true, errors: {}, message: "정기 지출이 등록되었습니다" }
    : toRecurringFailure(result.error, "등록 실패");
}

type RecurringKind = "expense" | "income";

// 정기 수입은 1~31일 또는 말일 일정으로 등록한다. 검증 schema 는 server action 과 공용이다.
async function createRecurringIncomeWrapper(
  _prev: FormState,
  fd: FormData,
): Promise<FormState> {
  const lastDay = fd.get("lastDay") === "true";
  const dayOfMonth = fd.get("dayOfMonth");
  if (!lastDay && (dayOfMonth === null || dayOfMonth === "")) {
    return {
      success: false,
      errors: { dayOfMonth: [MISSING_FIELD_MESSAGE.incomeDayOfMonth] },
      message: "",
    };
  }

  const raw = {
    name: String(fd.get("name") ?? ""),
    categoryUuid: String(fd.get("categoryUuid") ?? ""),
    amount: Number(fd.get("amount")),
    schedule: lastDay
      ? { kind: "LAST_DAY" }
      : { kind: "DAY_OF_MONTH", dayOfMonth: Number(dayOfMonth) },
  };
  const parsed = recurringIncomeSchema.safeParse(raw);
  if (!parsed.success) {
    const errors: Record<string, string[]> = {};
    for (const issue of parsed.error.issues) {
      const key = issue.path[0] === "schedule" ? "dayOfMonth" : String(issue.path[0] ?? "_form");
      (errors[key] ??= []).push(issue.message);
    }
    return { success: false, errors, message: "" };
  }
  const result = await createRecurringIncomeAction(
    parsed.data,
    String(fd.get("familyUuid") ?? ""),
  );
  return result.success
    ? { success: true, errors: {}, message: "정기 수입이 등록되었습니다" }
    : toRecurringFailure(result.error, "등록 실패");
}

export function AddTransactionDialog({
  open,
  onOpenChange,
  defaultType = "expense",
  defaultDate,
}: AddTransactionDialogProps) {
  const isDesktop = useMediaQuery("(min-width: 768px)");
  const sheetStyle = useTransactionSheetViewport(open, isDesktop);
  const { onBusyChange, handleOpenChange } = useDialogBusy(onOpenChange);

  // open && <Body /> — useActionState / useState 자동 reset 으로 stale state 회피 (PR #233 패턴)
  const body = open ? (
    <AddTransactionDialogBody
      key={defaultDate ?? "today"}
      onOpenChange={onOpenChange}
      onBusyChange={onBusyChange}
      defaultType={defaultType}
      defaultDate={defaultDate}
    />
  ) : null;

  if (isDesktop) {
    return (
      <Dialog open={open} onOpenChange={handleOpenChange}>
        <DialogContent className="max-h-[90dvh] max-w-[720px] flex flex-col overflow-hidden bg-bg-elev">
          <DialogHeader>
            <DialogTitle>거래 추가</DialogTitle>
          </DialogHeader>
          {body}
        </DialogContent>
      </Dialog>
    );
  }

  return (
    <Sheet open={open} onOpenChange={handleOpenChange}>
      <SheetContent
        side="bottom"
        style={sheetStyle}
        className="h-[100dvh] p-0 gap-0 bg-bg-elev"
      >
        <SheetHeader className="px-5 py-3 border-b border-border">
          <SheetTitle>거래 추가</SheetTitle>
        </SheetHeader>
        <div className="flex min-h-0 flex-1 flex-col">{body}</div>
      </SheetContent>
    </Sheet>
  );
}

interface AddTransactionDialogBodyProps {
  onOpenChange: (open: boolean) => void;
  onBusyChange: (isBusy: boolean) => void;
  defaultType: TransactionType;
  defaultDate?: string;
}

function AddTransactionDialogBody({
  onOpenChange,
  onBusyChange,
  defaultType,
  defaultDate,
}: AddTransactionDialogBodyProps) {
  const [activeTypeDraft, setActiveTypeDraft] =
    useState<TransactionType | null>(null);
  const activeType = activeTypeDraft ?? defaultType;

  const [categories, setCategories] = useState<CategoryResponse[]>([]);
  const [isLoadingCategories, setIsLoadingCategories] = useState(false);

  const familyUuid = useFamilyAtOpen();
  const closeDialog = () => onOpenChange(false);

  // 공용 필드
  const [amount, setAmount] = useState(0);
  const [categoryUuid, setCategoryUuid] = useState<string | null>(null);
  const [description, setDescription] = useState("");
  const [excludeFromBudget, setExcludeFromBudget] = useState(false);
  const refund = useRefundFields();

  // expense/income 전용
  const [date, setDate] = useState(() => defaultDate ?? toLocalDateInput());

  // recurring 전용
  const [name, setName] = useState("");
  // 날짜와 말일은 정기 수입도 함께 쓴다
  const schedule = useRecurringExpenseSchedule();
  const { dayOfMonth, lastDay } = schedule;
  const [recurringKind, setRecurringKind] = useState<RecurringKind>("expense");

  const [expenseState, expenseFormAction, isExpensePending] = useActionState(
    closeOnFamilyMismatch(createExpenseAction, closeDialog),
    initialExpenseState,
  );
  const paymentMethod = usePaymentMethodField({
    familyUuid,
    rejection: expenseState.errors?.paymentMethodUuid,
    onFamilyMismatch: closeDialog,
  });
  const [incomeState, incomeFormAction, isIncomePending] = useActionState(
    closeOnFamilyMismatch(createIncomeAction, closeDialog),
    initialIncomeState,
  );
  const [recurringState, recurringFormAction, isRecurringPending] =
    useActionState(
      closeOnFamilyMismatch(createRecurringWrapper, closeDialog),
      initialFormState,
    );
  const [recurringIncomeState, recurringIncomeFormAction, isRecurringIncomePending] =
    useActionState(
      closeOnFamilyMismatch(createRecurringIncomeWrapper, closeDialog),
      initialFormState,
    );

  useEffect(() => {
    let cancelled = false;
    // eslint-disable-next-line react-hooks/set-state-in-effect
    setIsLoadingCategories(true);
    getFamilyCategoriesAction()
      .then((result) => {
        if (cancelled) return;
        if (result.success) {
          setCategories(result.data);
        } else {
          toast.error(result.error.message);
        }
      })
      .catch(() => {
        if (!cancelled) toast.error("카테고리를 불러오는데 실패했습니다");
      })
      .finally(() => {
        if (!cancelled) setIsLoadingCategories(false);
      });
    return () => {
      cancelled = true;
    };
  }, []);

  useEffect(() => {
    if (expenseState.success) {
      toast.success(expenseState.message);
      onOpenChange(false);
    } else if (expenseState.message && !expenseState.success) {
      toast.error(expenseState.message);
    }
  }, [expenseState, onOpenChange]);

  useEffect(() => {
    if (incomeState.success) {
      toast.success(incomeState.message);
      onOpenChange(false);
    } else if (incomeState.message && !incomeState.success) {
      toast.error(incomeState.message);
    }
  }, [incomeState, onOpenChange]);

  useEffect(() => {
    if (recurringState.success) {
      toast.success(recurringState.message);
      onOpenChange(false);
    } else if (recurringState.message && !recurringState.success) {
      toast.error(recurringState.message);
    }
  }, [recurringState, onOpenChange]);

  useEffect(() => {
    if (recurringIncomeState.success) {
      toast.success(recurringIncomeState.message);
      onOpenChange(false);
    } else if (recurringIncomeState.message && !recurringIncomeState.success) {
      toast.error(recurringIncomeState.message);
    }
  }, [recurringIncomeState, onOpenChange]);

  // 선택 날짜와 공용 입력은 유지하고 정기 등록 전용 입력만 초기화한다.
  function resetRecurringFields() {
    setCategoryUuid(null);
    setName("");
    schedule.reset();
  }

  function handleTypeChange(type: TransactionType) {
    setActiveTypeDraft(type);
    paymentMethod.reset();
    resetRecurringFields();
  }

  function handleRecurringKindChange(kind: RecurringKind) {
    setRecurringKind(kind);
    resetRecurringFields();
  }

  const isRecurringIncome = activeType === "recurring" && recurringKind === "income";
  const activeRecurringState = isRecurringIncome ? recurringIncomeState : recurringState;
  let formAction = isRecurringIncome ? recurringIncomeFormAction : recurringFormAction;
  let errors: Record<string, string[] | undefined> | undefined =
    activeRecurringState.errors;
  let ctaLabel = isRecurringIncome ? "정기 수입" : "정기 지출";

  if (activeType === "expense") {
    formAction = expenseFormAction;
    errors = expenseState.errors;
    ctaLabel = "지출";
  } else if (activeType === "income") {
    formAction = incomeFormAction;
    errors = incomeState.errors;
    ctaLabel = "수입";
  }

  const isPending =
    isExpensePending || isIncomePending || isRecurringPending || isRecurringIncomePending;
  useReportBusy(isPending, onBusyChange);
  const missingField = getMissingField({
    type: activeType,
    amount,
    categoryUuid,
    date,
    name,
    dayOfMonth,
    payMonths: schedule.payMonths,
    recurringKind,
    lastDay,
    refundAmount: refund.refundAmount,
    refundedOn: refund.refundedOn,
    newPaymentMethodName: paymentMethod.newName,
  });

  return (
    <form action={formAction} className="flex min-h-0 flex-1 flex-col">
      <input type="hidden" name="familyUuid" value={familyUuid} />
      <fieldset disabled={isPending} className="contents">
        <div className="space-y-5 overflow-y-auto min-h-0 flex-1 px-5 py-4 md:p-0">
          {/* 3 segmented 토글 */}
          <RadioGroup
            form={DETACHED_FORM}
            value={activeType}
            onValueChange={(value) =>
              handleTypeChange(value as TransactionType)
            }
            aria-label="거래 종류"
            className="flex gap-1 rounded-xl bg-bg-muted p-1"
          >
            <RadioGroupItem
              value="expense"
              className={cn(
                "aspect-auto flex min-h-11 flex-1 items-center justify-center gap-1.5 rounded-lg border-0 py-2 text-sm font-semibold shadow-none transition-all",
                activeType === "expense"
                  ? "gradient-expense text-expense-fg shadow-sm"
                  : "text-fg-muted hover:text-fg",
              )}
            >
              <TrendingDown className="w-4 h-4" />
              지출
            </RadioGroupItem>
            <RadioGroupItem
              value="income"
              className={cn(
                "aspect-auto flex min-h-11 flex-1 items-center justify-center gap-1.5 rounded-lg border-0 py-2 text-sm font-semibold shadow-none transition-all",
                activeType === "income"
                  ? "gradient-income text-income-fg shadow-sm"
                  : "text-fg-muted hover:text-fg",
              )}
            >
              <TrendingUp className="w-4 h-4" />
              수입
            </RadioGroupItem>
            <RadioGroupItem
              value="recurring"
              className={cn(
                "aspect-auto flex min-h-11 flex-1 items-center justify-center gap-1.5 rounded-lg border-0 py-2 text-sm font-semibold shadow-none transition-all",
                activeType === "recurring"
                  ? "gradient-primary text-brand-fg shadow-sm"
                  : "text-fg-muted hover:text-fg",
              )}
            >
              <Repeat className="w-4 h-4" />
              정기 등록
            </RadioGroupItem>
          </RadioGroup>

          {activeType === "recurring" && (
            <RadioGroup
              form={DETACHED_FORM}
              value={recurringKind}
              onValueChange={(value) => handleRecurringKindChange(value as RecurringKind)}
              aria-label="정기 등록 종류"
              className="flex gap-1 rounded-xl bg-bg-muted p-1"
            >
              <RadioGroupItem
                value="expense"
                className={cn(
                  "aspect-auto flex min-h-11 flex-1 items-center justify-center rounded-lg border-0 py-2 text-sm font-semibold shadow-none transition-all",
                  recurringKind === "expense"
                    ? "bg-bg-elev text-expense shadow-sm"
                    : "text-fg-muted hover:text-fg",
                )}
              >
                지출
              </RadioGroupItem>
              <RadioGroupItem
                value="income"
                className={cn(
                  "aspect-auto flex min-h-11 flex-1 items-center justify-center rounded-lg border-0 py-2 text-sm font-semibold shadow-none transition-all",
                  recurringKind === "income"
                    ? "bg-bg-elev text-income shadow-sm"
                    : "text-fg-muted hover:text-fg",
                )}
              >
                수입
              </RadioGroupItem>
            </RadioGroup>
          )}

          <TransactionFormFields
            type={activeType}
            categories={categories}
            amount={amount}
            onAmountChange={setAmount}
            categoryUuid={categoryUuid}
            onCategoryChange={setCategoryUuid}
            description={description}
            onDescriptionChange={setDescription}
            excludeFromBudget={excludeFromBudget}
            onExcludeFromBudgetChange={setExcludeFromBudget}
            date={date}
            onDateChange={setDate}
            refund={refund}
            paymentMethod={paymentMethod}
            name={name}
            onNameChange={setName}
            dayOfMonth={dayOfMonth}
            onDayOfMonthChange={schedule.setDayOfMonth}
            recurringKind={recurringKind}
            lastDay={lastDay}
            onLastDayChange={schedule.setLastDay}
            expenseSchedule={schedule}
            isLoadingCategories={isLoadingCategories}
            errors={errors}
          />

          {/* _form 레벨 에러 (정기 등록 wrapper 전용) */}
          {activeType === "recurring" && activeRecurringState.errors._form && (
            <p className="text-sm text-expense">
              {activeRecurringState.errors._form[0]}
            </p>
          )}
        </div>
        <div className="sticky bottom-0 shrink-0 bg-bg-elev px-5 pt-4 safe-area-pb md:static md:px-0">
          {missingField && (
            <p
              id="transaction-form-missing-field"
              className="mb-2 text-xs text-fg-muted"
            >
              {MISSING_FIELD_MESSAGE[missingField]}
            </p>
          )}
          <div className="flex gap-2 pb-4">
            <Button
              type="button"
              variant="outline"
              className="flex-1"
              onClick={() => onOpenChange(false)}
            >
              취소
            </Button>
            <SubmitButton
              disabled={missingField !== null}
              aria-describedby={
                missingField ? "transaction-form-missing-field" : undefined
              }
              className={cn("flex-1 hover:opacity-90", {
                "gradient-expense text-expense-fg": activeType === "expense",
                "gradient-income text-income-fg": activeType === "income",
                "gradient-primary text-brand-fg": activeType !== "expense" && activeType !== "income",
              })}
              pendingText="추가 중..."
            >
              {ctaLabel} 추가
            </SubmitButton>
          </div>
        </div>
      </fieldset>
    </form>
  );
}
