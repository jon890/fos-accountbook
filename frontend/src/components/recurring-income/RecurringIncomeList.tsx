"use client";

import { Card, CardContent } from "@/components/ui/card";
import { EmptyState } from "@/components/empty/EmptyState";
import type { GetRecurringIncomesResponse } from "@/types/recurring-income";
import { Inbox } from "lucide-react";
import { RecurringIncomeItem } from "./RecurringIncomeItem";

interface RecurringIncomeListProps {
  data: GetRecurringIncomesResponse;
  /** 처리 여부를 조회한 달 (YYYY-MM) */
  month: string;
}

export function RecurringIncomeList({ data, month }: RecurringIncomeListProps) {
  const monthLabel = `${Number(month.slice(5, 7))}월`;

  return (
    <Card className="border border-border bg-bg-elev shadow-xl">
      <CardContent className="p-3 md:p-6">
        {data.items.length === 0 ? (
          <EmptyState
            icon={Inbox}
            title="등록된 정기 수입이 없습니다"
            description="화면 아래 가운데 + 버튼에서 정기 등록 → 수입을 고르면 월급 같은 수입을 정한 날 자동으로 기록해요."
          />
        ) : (
          <div className="divide-y divide-border">
            {data.items.map((item) => (
              <RecurringIncomeItem key={item.uuid} recurringIncome={item} monthLabel={monthLabel} />
            ))}
          </div>
        )}
      </CardContent>
    </Card>
  );
}
