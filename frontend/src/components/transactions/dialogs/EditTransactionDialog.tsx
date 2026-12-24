"use client";

import { updateExpenseAction } from "@/actions/expense/update-expense-action";
import { updateIncomeAction } from "@/actions/income/update-income-action";
import { deleteExpenseAction } from "@/actions/expense/delete-expense-action";
import { deleteIncomeAction } from "@/actions/income/delete-income-action";
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import {
  deleteRecurringExpenseAction,
  updateRecurringExpenseAction,
} from "@/actions/recurring-expense";
import { getFamilyCategoriesAction } from "@/actions/category/get-categories-action";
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
import type { ActionResult } from "@/lib/errors/action-error";
import type { UpdateExpenseFormState, Expense } from "@/types/expense";
import type { UpdateIncomeFormState, Income } from "@/types/income";
import type { RecurringExpense } from "@/types/recurring-expense";
import type { CategoryResponse } from "@/types/category";
import type { TransactionType } from "@/types/transaction";
import { updateRecurringExpenseSchema } from "@/lib/schemas/recurring-expense";
import { TrendingDown, TrendingUp, Repeat } from "lucide-react";
import { useActionState, useEffect, useState } from "react";
import { toast } from "sonner";

type TransactionUnion = Expense | Income | RecurringExpense;

interface EditTransactionDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  type: TransactionType;
  transaction: TransactionUnion;
  familyUuid?: string;
}

// recurring update action 시그니처 비호환 처리용 공용 FormState
type FormState = WithErrorCode<{
  success: boolean;
  errors: Record<string, string[]>;
  message: string;
}>;

const initialExpenseState: WithErrorCode<UpdateExpenseFormState> = {
  message: "",
  errors: {},
  success: false,
};
const initialIncomeState: WithErrorCode<UpdateIncomeFormState> = {
  message: "",
  errors: {},
  success: false,
};
const initialFormState: FormState = { success: false, errors: {}, message: "" };

function isRecurringExpense(t: TransactionUnion): t is RecurringExpense {
  return "dayOfMonth" in t;
}

function getDateInitial(t: TransactionUnion): string {
  return isRecurringExpense(t) ? "" : toLocalDateInput(t.date);
}

function getDescriptionInitial(t: TransactionUnion): string {
  return isRecurringExpense(t) ? "" : (t.description ?? "");
}

async function updateRecurringWrapper(
  _prev: FormState,
  fd: FormData,
): Promise<FormState> {
  const uuid = String(fd.get("uuid") ?? "");
  const parsed = parseRecurringExpenseForm(fd, updateRecurringExpenseSchema);
  if (!parsed.success) {
    return { success: false, errors: parsed.errors, message: "" };
  }
  const result = await updateRecurringExpenseAction(
    uuid,
    parsed.data,
    String(fd.get("familyUuid") ?? ""),
  );
  return result.success
    ? { success: true, errors: {}, message: "고정지출이 수정되었습니다" }
    : toRecurringFailure(result.error, "수정 실패");
}

export function EditTransactionDialog({
  open,
  onOpenChange,
  type,
  transaction,
  familyUuid,
}: EditTransactionDialogProps) {
  const isDesktop = useMediaQuery("(min-width: 768px)");
  const sheetStyle = useTransactionSheetViewport(open, isDesktop);
  const { onBusyChange, handleOpenChange } = useDialogBusy(onOpenChange);

  const title =
    type === "expense"
      ? "지출 수정"
      : type === "income"
        ? "수입 수정"
        : "고정지출 수정";

  const body = open ? (
    <EditTransactionDialogBody
      type={type}
      transaction={transaction}
      familyUuid={familyUuid}
      onOpenChange={onOpenChange}
      onBusyChange={onBusyChange}
    />
  ) : null;

  if (isDesktop) {
    return (
      <Dialog open={open} onOpenChange={handleOpenChange}>
        <DialogContent className="max-h-[90dvh] max-w-[720px] flex flex-col overflow-hidden bg-bg-elev">
          <DialogHeader>
            <DialogTitle>{title}</DialogTitle>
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
          <SheetTitle>{title}</SheetTitle>
        </SheetHeader>
        <div className="flex min-h-0 flex-1 flex-col">{body}</div>
      </SheetContent>
    </Sheet>
  );
}

interface EditTransactionDialogBodyProps {
  type: TransactionType;
  transaction: TransactionUnion;
  familyUuid?: string;
  onOpenChange: (open: boolean) => void;
  onBusyChange: (isBusy: boolean) => void;
}

function EditTransactionDialogBody({
  type,
  transaction,
  familyUuid,
  onOpenChange,
  onBusyChange,
}: EditTransactionDialogBodyProps) {
  const [categories, setCategories] = useState<CategoryResponse[]>([]);
  const [isLoadingCategories, setIsLoadingCategories] = useState(false);
  const [deleteOpen, setDeleteOpen] = useState(false);
  const [isDeleting, setIsDeleting] = useState(false);

  const recurring = isRecurringExpense(transaction) ? transaction : null;

  const [amount, setAmount] = useState(Number(transaction.amount));
  const [categoryUuid, setCategoryUuid] = useState<string | null>(
    transaction.categoryUuid,
  );
  const [initialDate] = useState(() => getDateInitial(transaction));
  const [date, setDate] = useState(initialDate);
  const [description, setDescription] = useState(() =>
    getDescriptionInitial(transaction),
  );
  const [excludeFromBudget, setExcludeFromBudget] = useState(
    () =>
      type === "expense" &&
      "excludeFromBudget" in transaction &&
      transaction.excludeFromBudget,
  );
  const refund = useRefundFields(
    "refundAmount" in transaction ? transaction : undefined,
  );
  const [name, setName] = useState(recurring?.name ?? "");
  const schedule = useRecurringExpenseSchedule(recurring ?? undefined);
  const scheduleChanged = Object.values(schedule.changed).some(Boolean);

  const closeDialog = () => onOpenChange(false);
  const [expenseState, expenseFormAction, isExpensePending] = useActionState(
    closeOnFamilyMismatch(updateExpenseAction, closeDialog),
    initialExpenseState,
  );
  const paymentMethod = usePaymentMethodField({
    familyUuid: transaction.familyUuid,
    value: "paymentMethodUuid" in transaction ? transaction : undefined,
    enabled: type === "expense",
    rejection: expenseState.errors?.paymentMethodUuid,
    onFamilyMismatch: closeDialog,
  });
  const [incomeState, incomeFormAction, isIncomePending] = useActionState(
    closeOnFamilyMismatch(updateIncomeAction, closeDialog),
    initialIncomeState,
  );
  const [recurringState, recurringFormAction, isRecurringPending] =
    useActionState(
      closeOnFamilyMismatch(updateRecurringWrapper, closeDialog),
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
      toast.success(expenseState.message || "지출이 수정되었습니다");
      onOpenChange(false);
    } else if (expenseState.message && !expenseState.success) {
      toast.error(expenseState.message);
    }
  }, [expenseState, onOpenChange]);

  useEffect(() => {
    if (incomeState.success) {
      toast.success(incomeState.message || "수입이 수정되었습니다");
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

  let formAction = recurringFormAction;
  let errors: Record<string, string[] | undefined> | undefined =
    recurringState.errors;
  let ctaLabel = "고정지출";

  if (type === "expense") {
    formAction = expenseFormAction;
    errors = expenseState.errors;
    ctaLabel = "지출";
  } else if (type === "income") {
    formAction = incomeFormAction;
    errors = incomeState.errors;
    ctaLabel = "수입";
  }

  const isRecurringTransaction = type === "recurring";
  const isPending = isExpensePending || isIncomePending || isRecurringPending;
  useReportBusy(isPending || isDeleting, onBusyChange);
  const missingField = getMissingField({
    type,
    amount,
    categoryUuid,
    date,
    name,
    dayOfMonth: schedule.dayOfMonth,
    lastDay: schedule.lastDay,
    payMonths: schedule.payMonths,
    refundAmount: refund.refundAmount,
    refundedOn: refund.refundedOn,
    newPaymentMethodName: paymentMethod.newName,
  });
  const destructiveActionLabel = isRecurringTransaction ? "종료" : "삭제";
  const destructivePendingLabel = isRecurringTransaction
    ? "종료 중..."
    : "삭제 중...";
  const destructiveTitle = isRecurringTransaction
    ? "고정지출 종료"
    : `${ctaLabel} 삭제`;
  const destructiveDescription = isRecurringTransaction
    ? "이 고정지출을 종료하시겠습니까? 기존 등록된 지출은 유지됩니다."
    : "이 거래를 삭제하시겠습니까? 이 작업은 되돌릴 수 없습니다.";

  async function handleDelete() {
    if (isDeleting || isPending) {
      return;
    }

    setIsDeleting(true);

    try {
      let result: ActionResult<void>;

      if (isRecurringTransaction) {
        result = await deleteRecurringExpenseAction(transaction.uuid);
      } else if (type === "expense") {
        result = await deleteExpenseAction(
          familyUuid ?? transaction.familyUuid,
          transaction.uuid,
        );
      } else {
        result = await deleteIncomeAction(
          familyUuid ?? transaction.familyUuid,
          transaction.uuid,
        );
      }

      if (result.success) {
        toast.success(
          isRecurringTransaction
            ? "고정지출이 종료되었습니다"
            : `${ctaLabel}이 삭제되었습니다`,
        );
        setDeleteOpen(false);
        onOpenChange(false);
      } else {
        toast.error(result.error.message);
      }
    } catch {
      toast.error(
        isRecurringTransaction
          ? "고정지출 종료에 실패했습니다"
          : `${ctaLabel} 삭제에 실패했습니다`,
      );
    } finally {
      setIsDeleting(false);
    }
  }

  return (
    <form action={formAction} className="flex min-h-0 flex-1 flex-col">
      <fieldset disabled={isPending} className="contents">
        <div className="space-y-5 overflow-y-auto min-h-0 flex-1 px-5 py-4 md:p-0">
          {/* 창을 연 채 화면이 다른 가족으로 바뀌어도 고치는 거래의 가족을 보낸다 */}
          <input
            type="hidden"
            name="familyUuid"
            value={transaction.familyUuid}
          />
          {/* type-specific hidden fields */}
          {type === "expense" && (
            <input type="hidden" name="expenseUuid" value={transaction.uuid} />
          )}
          {type === "income" && (
            <input type="hidden" name="incomeUuid" value={transaction.uuid} />
          )}
          {type === "recurring" && (
            <input type="hidden" name="uuid" value={transaction.uuid} />
          )}

          {/* 3 segmented 토글 — 현재 type 만 활성, 나머지 disabled */}
          <RadioGroup
            form={DETACHED_FORM}
            value={type}
            aria-label="거래 종류"
            className="flex gap-1 rounded-xl bg-bg-muted p-1"
          >
            <RadioGroupItem
              value="expense"
              disabled={type !== "expense"}
              className={cn(
                "aspect-auto flex min-h-11 flex-1 items-center justify-center gap-1.5 rounded-lg border-0 py-2 text-sm font-semibold shadow-none transition-all",
                type === "expense"
                  ? "gradient-expense text-expense-fg shadow-sm"
                  : "text-fg-muted opacity-40 cursor-not-allowed",
              )}
            >
              <TrendingDown className="w-4 h-4" />
              지출
            </RadioGroupItem>
            <RadioGroupItem
              value="income"
              disabled={type !== "income"}
              className={cn(
                "aspect-auto flex min-h-11 flex-1 items-center justify-center gap-1.5 rounded-lg border-0 py-2 text-sm font-semibold shadow-none transition-all",
                type === "income"
                  ? "gradient-income text-income-fg shadow-sm"
                  : "text-fg-muted opacity-40 cursor-not-allowed",
              )}
            >
              <TrendingUp className="w-4 h-4" />
              수입
            </RadioGroupItem>
            <RadioGroupItem
              value="recurring"
              disabled={type !== "recurring"}
              className={cn(
                "aspect-auto flex min-h-11 flex-1 items-center justify-center gap-1.5 rounded-lg border-0 py-2 text-sm font-semibold shadow-none transition-all",
                type === "recurring"
                  ? "gradient-primary text-brand-fg shadow-sm"
                  : "text-fg-muted opacity-40 cursor-not-allowed",
              )}
            >
              <Repeat className="w-4 h-4" />
              고정지출
            </RadioGroupItem>
          </RadioGroup>

          <TransactionFormFields
            type={type}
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
            submitDate={type !== "expense" || date !== initialDate}
            refund={refund}
            paymentMethod={paymentMethod}
            name={name}
            onNameChange={setName}
            expenseSchedule={schedule}
            submitChangedScheduleOnly
            isLoadingCategories={isLoadingCategories}
            errors={errors}
          />

          {recurring && scheduleChanged && (
            <p className="text-xs text-fg-muted">
              바꾼 납부 일정과 기록 방식은 내일부터 적용돼요.
              {recurring.recordMode === "CONFIRM" &&
                " 확인을 기다리던 건이 있으면 사라져요."}
            </p>
          )}

          {type === "recurring" && recurringState.errors._form && (
            <p className="text-sm text-expense">
              {recurringState.errors._form[0]}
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
              variant="ghost"
              className="text-expense"
              disabled={isDeleting || isPending}
              onClick={() => setDeleteOpen(true)}
            >
              {destructiveActionLabel}
            </Button>
            <Button
              type="button"
              variant="outline"
              className="flex-1"
              disabled={isDeleting}
              onClick={() => onOpenChange(false)}
            >
              취소
            </Button>
            <SubmitButton
              disabled={isDeleting || missingField !== null}
              aria-describedby={
                missingField ? "transaction-form-missing-field" : undefined
              }
              className={cn("flex-1 hover:opacity-90", {
                "gradient-expense text-expense-fg": type === "expense",
                "gradient-income text-income-fg": type === "income",
                "gradient-primary text-brand-fg": type !== "expense" && type !== "income",
              })}
              pendingText="수정 중..."
            >
              {ctaLabel} 수정
            </SubmitButton>
          </div>
        </div>
      </fieldset>
      <AlertDialog open={deleteOpen} onOpenChange={setDeleteOpen}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>{destructiveTitle}</AlertDialogTitle>
            <AlertDialogDescription>
              {destructiveDescription}
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel disabled={isDeleting}>취소</AlertDialogCancel>
            <AlertDialogAction
              variant="destructive"
              disabled={isDeleting || isPending}
              onClick={(event) => {
                event.preventDefault();
                void handleDelete();
              }}
            >
              {isDeleting ? destructivePendingLabel : destructiveActionLabel}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </form>
  );
}
