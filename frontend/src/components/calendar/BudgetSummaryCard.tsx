import Link from "next/link";
import { Fragment } from "react";
import { ArrowUpRight } from "lucide-react";
import { Progress } from "@/components/ui/progress";
import { cn } from "@/lib/client/utils";
import { formatCurrency } from "@/lib/utils/format";
import type { BudgetSummary } from "@/types/budget-item";

interface BudgetSummaryCardProps {
  summary: BudgetSummary;
}

interface BudgetLine {
  key: string;
  name: string;
  spent: number;
  limit: number;
  // 한도를 적용하는 줄인지. 생활비는 월 예산이 있으면 한도가 0 이어도 「남은 한도 0」 이다
  hasLimit: boolean;
}

export function BudgetSummaryCard({ summary }: BudgetSummaryCardProps) {
  const isEmpty = summary.total.limit === 0 && summary.items.length === 0;
  const lines: BudgetLine[] = [
    { key: "total", name: "예산", ...summary.total, hasLimit: summary.total.limit > 0 },
    { key: "living", name: "생활비", ...summary.living, hasLimit: summary.total.limit > 0 },
    ...summary.items.map((item) => ({
      key: item.budgetItemUuid,
      name: item.name,
      spent: item.spent,
      limit: item.limit,
      hasLimit: item.limit > 0,
    })),
  ];

  return (
    <Link href="/budget" aria-label="예산 요약, 예산 화면으로 이동"
      className="workspace-panel block p-4 transition-colors hover:border-workspace-accent focus-visible:outline-2 focus-visible:outline-workspace-accent md:p-5">
      <div className="mb-3 flex items-center justify-between gap-2">
        <div>
          <p className="workspace-kicker mb-1">선택한 달</p>
          <h2 className="workspace-section-title">예산 요약</h2>
        </div>
        <ArrowUpRight aria-hidden="true" className="size-5 text-workspace-muted" />
      </div>
      <div className="space-y-3">
          {isEmpty ? (
            <p className="text-sm text-fg-muted">예산 항목을 만들면 여기서 볼 수 있어요</p>
          ) : (
            lines.map((line) => (
              <Fragment key={line.key}>
                <BudgetSummaryLine line={line} />
                {line.key === "living" && summary.allocationExceeded && (
                  <p className="text-xs text-expense">항목 한도가 예산을 넘었어요</p>
                )}
              </Fragment>
            ))
          )}
      </div>
    </Link>
  );
}

function BudgetSummaryLine({ line }: { line: BudgetLine }) {
  const { hasLimit } = line;
  // spent / limit * 100 은 부동소수점 오차로 102.5 가 102 로 내림될 수 있어 곱셈을 먼저 한다
  const percent = hasLimit && line.limit > 0 ? Math.round((line.spent * 100) / line.limit) : 0;
  const isOver = hasLimit && line.spent > line.limit;
  // 한도 0 에서 쓴 금액이 있으면 비율이 없으므로 「초과」 로 보인다
  const percentLabel = line.limit > 0 ? `${percent}%` : isOver ? "초과" : "0%";
  const barValue = line.limit > 0 ? Math.min(percent, 100) : isOver ? 100 : 0;
  const amountClass = cn("num font-semibold", isOver ? "text-expense" : "text-fg");

  return (
    <div className={cn("space-y-2", line.key !== "total" && "border-t border-workspace-line pt-3")}>
      {line.key === "total" ? (
        <>
          <div className="flex items-start justify-between gap-2">
            <div>
              <p className="text-xs text-workspace-muted"><span>예산</span> 사용 금액</p>
              <p className={cn("workspace-amount text-2xl md:text-[28px]", isOver ? "text-workspace-danger" : "text-workspace-ink")}>{formatCurrency(line.spent)}</p>
            </div>
            {hasLimit && <span className={cn("workspace-badge shrink-0", isOver && "bg-workspace-danger-soft text-workspace-danger")}>{percentLabel}</span>}
          </div>
          {hasLimit && <p className="num text-xs text-workspace-muted">예산 {formatCurrency(line.limit)}</p>}
        </>
      ) : (
        <div className="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1 text-sm">
          <span className="font-medium text-workspace-muted">{line.name}</span>
          <span className="num ml-auto text-right text-workspace-muted">
            <span className={amountClass}>{formatCurrency(line.spent)}</span>
            {hasLimit && ` / ${formatCurrency(line.limit)}`}
          </span>
        </div>
      )}
      {hasLimit && (
        <div className="flex items-center gap-3">
          <Progress value={barValue} aria-label={`${line.name} 사용률`}
            className={cn("h-1.5 bg-workspace-subtle [&>[data-slot=progress-indicator]]:bg-workspace-accent", isOver && "[&>[data-slot=progress-indicator]]:bg-workspace-danger")} />
          {line.key !== "total" && <span className={cn("num w-9 shrink-0 text-right text-xs", isOver && "text-workspace-danger")}>{percentLabel}</span>}
        </div>
      )}
    </div>
  );
}
