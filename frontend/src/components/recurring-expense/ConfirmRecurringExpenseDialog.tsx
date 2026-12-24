"use client";

import { confirmRecurringExpenseAction } from "@/actions/recurring-expense";
import { useFamilyAtOpen } from "@/components/families/screen-family";
import { closeIfFamilyMismatch } from "@/components/transactions/dialogs/family-mismatch";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetHeader,
  SheetTitle,
} from "@/components/ui/sheet";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { useAppRouter } from "@/lib/client/navigation";
import { ErrorCode } from "@/lib/errors/error-code";
import { confirmRecurringExpenseSchema } from "@/lib/schemas/recurring-expense";
import { confirmDateRange, monthDayLabel } from "@/lib/utils/recurring-expense-schedule";
import type { PendingConfirmation } from "@/types/recurring-expense";
import { useState, type FormEvent } from "react";
import { toast } from "sonner";

interface ConfirmRecurringExpenseDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  pending: PendingConfirmation;
}

const TITLE = "확인하고 기록";

/** 다른 사람이 먼저 기록했거나 설정이 바뀌어 이 대기가 더는 없다. 창을 닫고 목록을 새로 읽는다 */
const GONE_CODES: readonly ErrorCode[] = [
  ErrorCode.RECURRING_EXPENSE_ALREADY_RECORDED,
  ErrorCode.RECURRING_EXPENSE_NOT_FOUND,
  ErrorCode.RECURRING_EXPENSE_NOT_CONFIRMABLE,
];

export function ConfirmRecurringExpenseDialog({
  open,
  onOpenChange,
  pending,
}: ConfirmRecurringExpenseDialogProps) {
  const isDesktop = useMediaQuery("(min-width: 768px)");
  const [isSaving, setIsSaving] = useState(false);
  const description = `${pending.name} · ${monthDayLabel(pending.dueDate)} 납부 예정`;
  // 열 때마다 본문을 새로 만들어 앞서 고친 값이 남지 않게 한다
  const body = open ? (
    <ConfirmRecurringExpenseBody
      pending={pending}
      isSaving={isSaving}
      onSavingChange={setIsSaving}
      onClose={() => onOpenChange(false)}
    />
  ) : null;

  // 기록하는 동안 닫고 다른 대기를 열면 늦게 온 응답이 새 창을 닫는다. 응답을 받을 때까지 열어 둔다
  function handleOpenChange(nextOpen: boolean) {
    if (!isSaving) onOpenChange(nextOpen);
  }

  if (isDesktop) {
    return (
      <Dialog open={open} onOpenChange={handleOpenChange}>
        <DialogContent className="max-w-md bg-bg-elev">
          <DialogHeader>
            <DialogTitle>{TITLE}</DialogTitle>
            <DialogDescription>{description}</DialogDescription>
          </DialogHeader>
          {body}
        </DialogContent>
      </Dialog>
    );
  }

  return (
    <Sheet open={open} onOpenChange={handleOpenChange}>
      <SheetContent side="bottom" className="h-auto max-h-[90dvh] overflow-y-auto bg-bg-elev">
        <SheetHeader>
          <SheetTitle>{TITLE}</SheetTitle>
          <SheetDescription>{description}</SheetDescription>
        </SheetHeader>
        <div className="safe-area-pb">
          <div className="px-4 pb-4">{body}</div>
        </div>
      </SheetContent>
    </Sheet>
  );
}

function ConfirmRecurringExpenseBody({
  pending,
  isSaving,
  onSavingChange,
  onClose,
}: {
  pending: PendingConfirmation;
  isSaving: boolean;
  onSavingChange: (isSaving: boolean) => void;
  onClose: () => void;
}) {
  const router = useAppRouter();
  const familyAtOpen = useFamilyAtOpen();
  const [amount, setAmount] = useState(String(pending.amount));
  const [date, setDate] = useState(pending.dueDate);

  const range = confirmDateRange(pending.yearMonth, pending.dueDate);
  const parsed = confirmRecurringExpenseSchema.safeParse({
    yearMonth: pending.yearMonth,
    amount: amount === "" ? undefined : Number(amount),
    date,
  });
  const isDateOutOfRange = date !== "" && (date < range.min || date > range.max);
  const problem =
    parsed.error?.issues[0]?.message ??
    (isDateOutOfRange
      ? `${monthDayLabel(range.min)}부터 ${monthDayLabel(range.max)}까지 고를 수 있어요`
      : null);

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (isSaving || problem || !parsed.success) return;

    onSavingChange(true);
    try {
      const result = await confirmRecurringExpenseAction(
        pending.recurringExpenseUuid,
        parsed.data,
        familyAtOpen,
      );
      if (result.success) {
        toast.success("고정지출을 기록했어요");
        onClose();
      } else if (GONE_CODES.includes(result.error.code)) {
        toast.error(result.error.message);
        onClose();
        router.refresh();
      } else if (!closeIfFamilyMismatch(result.error, onClose)) {
        toast.error(result.error.message);
      }
    } catch {
      // 응답을 받지 못해 기록됐는지 모른다. 목록을 새로 읽어 남은 대기를 보인다
      toast.error("고정지출을 기록하지 못했습니다");
      router.refresh();
    } finally {
      onSavingChange(false);
    }
  }

  return (
    <form onSubmit={handleSubmit} noValidate>
      <fieldset disabled={isSaving} className="space-y-4">
        <div className="space-y-2">
          <Label htmlFor="confirm-amount">낸 금액 (원)</Label>
          <Input
            id="confirm-amount"
            type="number"
            inputMode="decimal"
            min={0}
            step="any"
            className="num text-lg"
            value={amount}
            onChange={(e) => setAmount(e.target.value)}
          />
          <p className="text-xs text-fg-subtle">고쳐도 정기 지출에 정해 둔 금액은 그대로예요</p>
        </div>

        <div className="space-y-2">
          <Label htmlFor="confirm-date">낸 날짜</Label>
          <Input
            id="confirm-date"
            type="date"
            min={range.min}
            max={range.max}
            value={date}
            onChange={(e) => setDate(e.target.value)}
          />
        </div>

        {problem && (
          <p id="confirm-problem" className="text-xs text-fg-muted">
            {problem}
          </p>
        )}
        <div className="flex gap-2">
          <Button type="button" variant="outline" className="min-h-11 flex-1" onClick={onClose}>
            취소
          </Button>
          <Button
            type="submit"
            disabled={problem !== null}
            aria-describedby={problem ? "confirm-problem" : undefined}
            className="min-h-11 flex-1 gradient-primary text-brand-fg hover:opacity-90"
          >
            {isSaving ? "기록 중..." : "기록"}
          </Button>
        </div>
      </fieldset>
    </form>
  );
}
