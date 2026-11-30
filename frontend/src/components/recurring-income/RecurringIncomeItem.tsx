"use client";

import { TransactionRow } from "@/components/transactions/TransactionRow";
import { cn } from "@/lib/client/utils";
import type { RecurringIncome } from "@/types/recurring-income";
import { useState } from "react";
import { EditRecurringIncomeDialog } from "./EditRecurringIncomeDialog";

interface RecurringIncomeItemProps {
  recurringIncome: RecurringIncome;
  /** 조회한 달 표시 (예: 「4월」) */
  monthLabel: string;
}

export function scheduleLabel(recurringIncome: RecurringIncome): string {
  return recurringIncome.schedule.kind === "LAST_DAY"
    ? "매월 말일"
    : `매월 ${recurringIncome.schedule.dayOfMonth}일`;
}

export function RecurringIncomeItem({ recurringIncome, monthLabel }: RecurringIncomeItemProps) {
  const [isEditOpen, setIsEditOpen] = useState(false);
  const processed = recurringIncome.processedForMonth;

  return (
    <>
      <TransactionRow
        tx={{
          uuid: recurringIncome.uuid,
          amount: recurringIncome.amount,
          description: recurringIncome.name,
          category: {
            uuid: recurringIncome.category?.uuid ?? "",
            name: recurringIncome.category?.name ?? "미분류",
            icon: recurringIncome.category?.icon ?? "💰",
            color: recurringIncome.category?.color,
          },
        }}
        variant="compact"
        kind="income"
        metadata={scheduleLabel(recurringIncome)}
        trailing={
          <span
            className={cn(
              "mt-1 rounded-full px-2 py-0.5 text-[11px] font-medium",
              processed ? "bg-brand-50 text-brand-700" : "bg-bg-muted text-fg-muted",
            )}
          >
            {monthLabel} {processed ? "기록됨" : "기록 전"}
          </span>
        }
        onEdit={() => setIsEditOpen(true)}
      />

      <EditRecurringIncomeDialog
        open={isEditOpen}
        onOpenChange={setIsEditOpen}
        recurringIncome={recurringIncome}
      />
    </>
  );
}
