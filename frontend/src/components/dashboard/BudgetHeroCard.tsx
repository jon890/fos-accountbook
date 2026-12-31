import { ArrowUpRight } from "lucide-react";
import { cn } from "@/lib/client/utils";
import { formatCurrency } from "@/lib/utils/format";

interface BudgetHeroCardProps {
  remainingBudget: number;
  monthlyExpense: number;
  budget: number;
  daysRemaining: number;
}

export function BudgetHeroCard({
  remainingBudget,
  monthlyExpense,
  budget,
  daysRemaining,
}: BudgetHeroCardProps) {
  const hasBudget = budget > 0;
  const pct = hasBudget
    ? Math.min(100, Math.round((monthlyExpense / budget) * 100))
    : 0;
  const isExceeded = remainingBudget < 0;

  return (
    <div className="flex h-full flex-col justify-between gap-4">
      <div>
        <div className="flex items-center justify-between gap-2">
          <p className="workspace-kicker">이번 달 남은 예산</p>
          <ArrowUpRight aria-hidden="true" className="size-5 text-workspace-muted" />
        </div>
        <p className={cn("workspace-display mt-2", isExceeded && "text-workspace-danger")}>
          {isExceeded ? `-${formatCurrency(Math.abs(remainingBudget))}` : formatCurrency(Math.abs(remainingBudget))}
        </p>
      </div>
      {hasBudget ? (
        <div>
          <div className="mb-2 flex flex-wrap items-center justify-between gap-2 text-xs text-workspace-muted">
            <span><span className="num font-semibold text-workspace-ink">{formatCurrency(monthlyExpense)}</span><span> / {formatCurrency(budget)} 사용</span></span>
            <span className="workspace-badge">{daysRemaining}일 남음</span>
          </div>
          <div className="h-2.5 overflow-hidden rounded-full bg-workspace-subtle">
            <div className={cn("h-full rounded-full transition-all", isExceeded ? "bg-workspace-danger" : "bg-workspace-accent")} style={{ width: `${pct}%` }} />
          </div>
        </div>
      ) : <p className="text-sm text-workspace-muted">예산 미설정</p>}
    </div>
  );
}
