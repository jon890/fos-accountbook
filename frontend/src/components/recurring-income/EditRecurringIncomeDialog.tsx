"use client";

import { getFamilyCategoriesAction } from "@/actions/category/get-categories-action";
import {
  endRecurringIncomeAction,
  updateRecurringIncomeAction,
} from "@/actions/recurring-income";
import { useFamilyAtOpen } from "@/components/families/screen-family";
import { closeIfFamilyMismatch } from "@/components/transactions/dialogs/family-mismatch";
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
import { Button } from "@/components/ui/button";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Sheet, SheetContent, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { TransactionFormFields } from "@/components/transactions/forms/TransactionFormFields";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { useTransactionSheetViewport } from "@/hooks/useTransactionSheetViewport";
import { getMissingField, MISSING_FIELD_MESSAGE } from "@/lib/client/transaction-form-readiness";
import type { CategoryResponse } from "@/types/category";
import type {
  RecurringIncome,
  RecurringIncomeSchedule,
  UpdateRecurringIncomeRequest,
} from "@/types/recurring-income";
import { useEffect, useState, type FormEvent } from "react";
import { toast } from "sonner";

interface EditRecurringIncomeDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  recurringIncome: RecurringIncome;
}

const TITLE = "정기 수입 수정";

export function EditRecurringIncomeDialog({
  open,
  onOpenChange,
  recurringIncome,
}: EditRecurringIncomeDialogProps) {
  const isDesktop = useMediaQuery("(min-width: 768px)");
  const sheetStyle = useTransactionSheetViewport(open, isDesktop);
  // 열 때마다 body 를 새로 만들어 이전 입력이 남지 않게 한다
  const body = open ? (
    <EditRecurringIncomeBody recurringIncome={recurringIncome} onOpenChange={onOpenChange} />
  ) : null;

  if (isDesktop) {
    return (
      <Dialog open={open} onOpenChange={onOpenChange}>
        <DialogContent className="max-h-[90dvh] max-w-[720px] flex flex-col overflow-hidden bg-bg-elev">
          <DialogHeader>
            <DialogTitle>{TITLE}</DialogTitle>
          </DialogHeader>
          {body}
        </DialogContent>
      </Dialog>
    );
  }

  return (
    <Sheet open={open} onOpenChange={onOpenChange}>
      <SheetContent side="bottom" style={sheetStyle} className="h-[100dvh] p-0 gap-0 bg-bg-elev">
        <SheetHeader className="px-5 py-3 border-b border-border">
          <SheetTitle>{TITLE}</SheetTitle>
        </SheetHeader>
        <div className="flex min-h-0 flex-1 flex-col">{body}</div>
      </SheetContent>
    </Sheet>
  );
}

function sameSchedule(a: RecurringIncomeSchedule, b: RecurringIncomeSchedule): boolean {
  if (a.kind !== b.kind) return false;
  return a.kind === "LAST_DAY" || a.dayOfMonth === b.dayOfMonth;
}

function EditRecurringIncomeBody({
  recurringIncome,
  onOpenChange,
}: {
  recurringIncome: RecurringIncome;
  onOpenChange: (open: boolean) => void;
}) {
  const initial = recurringIncome;
  const familyAtOpen = useFamilyAtOpen();
  const [categories, setCategories] = useState<CategoryResponse[]>([]);
  const [isLoadingCategories, setIsLoadingCategories] = useState(true);
  const [name, setName] = useState(initial.name);
  const [amount, setAmount] = useState(initial.amount);
  const [categoryUuid, setCategoryUuid] = useState<string | null>(initial.categoryUuid);
  const [lastDay, setLastDay] = useState(initial.schedule.kind === "LAST_DAY");
  const [dayOfMonth, setDayOfMonth] = useState<number | undefined>(
    initial.schedule.kind === "DAY_OF_MONTH" ? initial.schedule.dayOfMonth : undefined,
  );
  const [isSaving, setIsSaving] = useState(false);
  const [endOpen, setEndOpen] = useState(false);
  const [isEnding, setIsEnding] = useState(false);

  useEffect(() => {
    let cancelled = false;
    getFamilyCategoriesAction()
      .then((result) => {
        if (cancelled) return;
        if (result.success) setCategories(result.data);
        else toast.error(result.error.message);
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

  const missingField = getMissingField({
    type: "recurring",
    recurringKind: "income",
    amount,
    categoryUuid,
    date: "",
    name,
    dayOfMonth,
    lastDay,
  });
  const isBusy = isSaving || isEnding;

  /** 바뀐 필드만 보낸다. 일정을 바꾸지 않으면 백엔드가 적용 시작일을 유지한다. */
  function changedFields(): UpdateRecurringIncomeRequest {
    const changes: UpdateRecurringIncomeRequest = {};
    if (name.trim() !== initial.name) changes.name = name.trim();
    if (amount !== initial.amount) changes.amount = amount;
    if (categoryUuid && categoryUuid !== initial.categoryUuid) changes.categoryUuid = categoryUuid;
    const schedule: RecurringIncomeSchedule = lastDay
      ? { kind: "LAST_DAY" }
      : { kind: "DAY_OF_MONTH", dayOfMonth: dayOfMonth ?? 0 };
    if (!sameSchedule(schedule, initial.schedule)) changes.schedule = schedule;
    return changes;
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (isBusy || missingField) return;
    const changes = changedFields();
    if (Object.keys(changes).length === 0) {
      onOpenChange(false);
      return;
    }
    setIsSaving(true);
    try {
      const result = await updateRecurringIncomeAction(initial.uuid, changes, familyAtOpen);
      if (result.success) {
        toast.success("정기 수입이 수정되었습니다");
        onOpenChange(false);
      } else if (!closeIfFamilyMismatch(result.error, () => onOpenChange(false))) {
        toast.error(result.error.message);
      }
    } catch {
      toast.error("정기 수입 수정에 실패했습니다");
    } finally {
      setIsSaving(false);
    }
  }

  async function handleEnd() {
    if (isBusy) return;
    setIsEnding(true);
    try {
      const result = await endRecurringIncomeAction(initial.uuid);
      if (result.success) {
        toast.success("정기 수입이 종료되었습니다");
        setEndOpen(false);
        onOpenChange(false);
      } else {
        toast.error(result.error.message);
      }
    } catch {
      toast.error("정기 수입 종료에 실패했습니다");
    } finally {
      setIsEnding(false);
    }
  }

  const scheduleChanged =
    !sameSchedule(
      lastDay ? { kind: "LAST_DAY" } : { kind: "DAY_OF_MONTH", dayOfMonth: dayOfMonth ?? 0 },
      initial.schedule,
    );

  return (
    <form onSubmit={handleSubmit} className="flex min-h-0 flex-1 flex-col">
      <fieldset disabled={isBusy} className="contents">
        <div className="space-y-5 overflow-y-auto min-h-0 flex-1 px-5 py-4 md:p-0">
          <TransactionFormFields
            type="recurring"
            recurringKind="income"
            categories={categories}
            amount={amount}
            onAmountChange={setAmount}
            categoryUuid={categoryUuid}
            onCategoryChange={setCategoryUuid}
            description=""
            onDescriptionChange={() => {}}
            name={name}
            onNameChange={setName}
            dayOfMonth={dayOfMonth}
            onDayOfMonthChange={setDayOfMonth}
            lastDay={lastDay}
            onLastDayChange={setLastDay}
            isLoadingCategories={isLoadingCategories}
          />
          {scheduleChanged && (
            <p className="text-xs text-fg-muted">일정을 바꾸면 내일부터 새 날짜가 적용돼요</p>
          )}
          <p className="text-xs text-fg-subtle">
            이미 기록된 수입의 금액과 날짜는 바뀌지 않아요. 지난 기록은 수입 내역에서 고쳐 주세요.
          </p>
        </div>
        <div className="sticky bottom-0 shrink-0 bg-bg-elev px-5 pt-4 safe-area-pb md:static md:px-0">
          {missingField && (
            <p id="recurring-income-missing-field" className="mb-2 text-xs text-fg-muted">
              {MISSING_FIELD_MESSAGE[missingField]}
            </p>
          )}
          <div className="flex gap-2 pb-4">
            <Button
              type="button"
              variant="ghost"
              className="text-expense"
              onClick={() => setEndOpen(true)}
            >
              종료
            </Button>
            <Button
              type="button"
              variant="outline"
              className="flex-1"
              onClick={() => onOpenChange(false)}
            >
              취소
            </Button>
            <Button
              type="submit"
              disabled={missingField !== null}
              aria-describedby={missingField ? "recurring-income-missing-field" : undefined}
              className="flex-1 gradient-income text-income-fg hover:opacity-90"
            >
              {isSaving ? "수정 중..." : "정기 수입 수정"}
            </Button>
          </div>
        </div>
      </fieldset>
      <AlertDialog open={endOpen} onOpenChange={setEndOpen}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>정기 수입 종료</AlertDialogTitle>
            <AlertDialogDescription>
              이 정기 수입을 종료할까요? 이미 기록된 수입은 그대로 남아요.
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel disabled={isEnding}>취소</AlertDialogCancel>
            <AlertDialogAction
              variant="destructive"
              disabled={isEnding}
              onClick={(event) => {
                event.preventDefault();
                void handleEnd();
              }}
            >
              {isEnding ? "종료 중..." : "종료"}
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </form>
  );
}
