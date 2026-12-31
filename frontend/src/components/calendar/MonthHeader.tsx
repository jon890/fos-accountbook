import { ChevronLeft, ChevronRight } from "lucide-react";
import { Button } from "@/components/ui/button";

interface MonthHeaderProps {
  year: number;
  month: number;
  onMove: (direction: -1 | 1) => void;
  isNavigationPending: boolean;
}

export function MonthHeader({
  year,
  month,
  onMove,
  isNavigationPending,
}: MonthHeaderProps) {
  const isFirstMonth = year === 2000 && month === 1;
  const isLastMonth = year === 2100 && month === 12;

  return (
    <div className="flex flex-wrap items-end justify-between gap-4">
      <div className="min-w-0">
        <p className="workspace-kicker mb-1">가계부 · 월별 기록</p>
        <h1 className="workspace-page-title"><span className="num">{year}</span>년 <span className="num">{month}</span>월</h1>
      </div>
      <div className="flex items-center gap-1 rounded-workspace-control border border-workspace-line bg-workspace-surface p-1">
        <Button variant="ghost" className="size-9 rounded-md text-workspace-muted hover:bg-workspace-subtle" aria-label="이전 달" disabled={isNavigationPending || isFirstMonth} onClick={() => onMove(-1)}>
          <ChevronLeft className="size-4" />
        </Button>
        <span className="num min-w-14 text-center text-sm font-semibold text-workspace-ink">{month}월</span>
        <Button variant="ghost" className="size-9 rounded-md text-workspace-muted hover:bg-workspace-subtle" aria-label="다음 달" disabled={isNavigationPending || isLastMonth} onClick={() => onMove(1)}>
          <ChevronRight className="size-4" />
        </Button>
      </div>
    </div>
  );
}
