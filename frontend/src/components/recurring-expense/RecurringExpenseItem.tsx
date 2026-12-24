"use client";

import { EditTransactionDialog } from "@/components/transactions/dialogs/EditTransactionDialog";
import { TransactionRow } from "@/components/transactions/TransactionRow";
import { cn } from "@/lib/client/utils";
import {
  monthStatusLabel,
  payScheduleLabel,
  RECORD_MODE_LABEL,
} from "@/lib/utils/recurring-expense-schedule";
import type {
  RecurringExpense,
  RecurringExpenseMonthStatus,
} from "@/types/recurring-expense";
import { useState } from "react";

interface RecurringExpenseItemProps {
  recurringExpense: RecurringExpense;
  /** 조회한 달의 이름. 「이번 달」 이나 「6월」 */
  queriedMonth: string;
}

const STATUS_CLASS: Record<RecurringExpenseMonthStatus, string> = {
  NOT_DUE: "bg-bg-muted text-fg-muted",
  RECORDED: "bg-brand-50 text-brand-700",
  NOT_APPLIED: "bg-bg-muted text-fg-muted",
  PENDING: "bg-warning/20 text-fg",
  SCHEDULED: "bg-bg-muted text-fg-muted",
  MISSED: "bg-expense/10 text-expense",
};

export function RecurringExpenseItem({
  recurringExpense,
  queriedMonth,
}: RecurringExpenseItemProps) {
  const [isEditOpen, setIsEditOpen] = useState(false);
  const category = {
    uuid: recurringExpense.category?.uuid ?? "",
    name: recurringExpense.category?.name ?? "미분류",
    icon: recurringExpense.category?.icon ?? "📁",
    color: recurringExpense.category?.color,
  };

  return (
    <>
      <TransactionRow
        tx={{
          uuid: recurringExpense.uuid,
          amount: recurringExpense.amount,
          description: recurringExpense.name,
          category,
        }}
        variant="compact"
        metadata={`${payScheduleLabel(recurringExpense)} · ${RECORD_MODE_LABEL[recurringExpense.recordMode]}`}
        trailing={
          <span
            className={cn(
              "mt-1 rounded-full px-2 py-0.5 text-[11px] font-medium",
              STATUS_CLASS[recurringExpense.monthStatus],
            )}
          >
            {monthStatusLabel(recurringExpense.monthStatus, queriedMonth)}
          </span>
        }
        onEdit={() => setIsEditOpen(true)}
      />

      <EditTransactionDialog
        open={isEditOpen}
        onOpenChange={setIsEditOpen}
        type="recurring"
        transaction={recurringExpense}
      />
    </>
  );
}
