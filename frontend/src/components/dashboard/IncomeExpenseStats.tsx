import { TrendingDown, TrendingUp } from "lucide-react";
import { formatCurrency } from "@/lib/utils/format";

interface IncomeExpenseStatsProps {
  monthlyIncome: number;
  monthlyExpense: number;
}

export function IncomeExpenseStats({
  monthlyIncome,
  monthlyExpense,
}: IncomeExpenseStatsProps) {
  return (
    <div className="grid grid-cols-2 divide-x divide-workspace-line">
      <div className="pr-3 md:pr-5">
        <div className="flex items-center gap-1.5 mb-1">
          <TrendingUp className="size-4 text-workspace-positive" />
          <p className="text-xs md:text-sm font-medium text-fg-muted">
            이번 달 수입
          </p>
        </div>
        <p className="workspace-amount text-xl text-workspace-positive md:text-2xl">
          {formatCurrency(monthlyIncome)}
        </p>
      </div>

      <div className="pl-4 md:pl-5">
        <div className="flex items-center gap-1.5 mb-1">
          <TrendingDown className="size-4 text-workspace-danger" />
          <p className="text-xs md:text-sm font-medium text-fg-muted">
            이번 달 지출
          </p>
        </div>
        <p className="workspace-amount text-xl text-workspace-danger md:text-2xl">
          {formatCurrency(monthlyExpense)}
        </p>
      </div>
    </div>
  );
}
