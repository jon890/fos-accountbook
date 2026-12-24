"use client";

import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import { formatCurrency } from "@/lib/utils/format";
import { monthDayLabel } from "@/lib/utils/recurring-expense-schedule";
import type { PendingConfirmation } from "@/types/recurring-expense";
import { useState } from "react";
import { ConfirmRecurringExpenseDialog } from "./ConfirmRecurringExpenseDialog";

interface PendingConfirmationListProps {
  items: PendingConfirmation[];
}

/** 확인해야 기록되는 납부 건. 조회한 달과 관계없이 오늘 기준으로 보인다. */
export function PendingConfirmationList({ items }: PendingConfirmationListProps) {
  // 기록하면 항목이 목록에서 먼저 사라지므로, 창은 목록이 아니라 고른 값을 들고 닫힌다
  const [selected, setSelected] = useState<PendingConfirmation | null>(null);
  const [isOpen, setIsOpen] = useState(false);

  return (
    <>
      {items.length > 0 && (
        <Card className="border border-border bg-bg-elev shadow-xl">
          <CardContent className="p-4 md:p-6">
            <h2 className="text-sm font-semibold text-fg">확인 대기 {items.length}건</h2>
            <p className="mt-1 text-xs text-fg-muted">
              금액과 날짜를 확인하면 지출로 기록돼요
            </p>
            <ul className="mt-3 divide-y divide-border">
              {items.map((item) => (
                <li
                  key={`${item.recurringExpenseUuid}:${item.yearMonth}`}
                  className="flex items-center justify-between gap-3 py-3 last:pb-0"
                >
                  <div className="min-w-0">
                    <p className="truncate text-sm font-medium text-fg">
                      <span aria-hidden="true">{item.category?.icon ?? "📁"}</span> {item.name}
                    </p>
                    <p className="text-xs text-fg-muted">
                      {monthDayLabel(item.dueDate)} 납부 ·{" "}
                      <span className="num">{formatCurrency(item.amount)}</span>
                    </p>
                  </div>
                  <Button
                    type="button"
                    variant="outline"
                    className="min-h-11 shrink-0"
                    aria-label={`${item.name} ${monthDayLabel(item.dueDate)} 납부 확인하고 기록`}
                    onClick={() => {
                      setSelected(item);
                      setIsOpen(true);
                    }}
                  >
                    확인하고 기록
                  </Button>
                </li>
              ))}
            </ul>
          </CardContent>
        </Card>
      )}

      {selected && (
        <ConfirmRecurringExpenseDialog
          open={isOpen}
          onOpenChange={setIsOpen}
          pending={selected}
        />
      )}
    </>
  );
}
