"use client";

import { cn } from "@/lib/client/utils";
import { useSearchParams } from "next/navigation";
import { useAppRouter, useNavigationPending } from "@/lib/client/navigation";

export type RecurringKind = "expense" | "income";

const KINDS: { id: RecurringKind; label: string }[] = [
  { id: "expense", label: "지출" },
  { id: "income", label: "수입" },
];

/** 정기 등록 탭 안에서 지출·수입 설정을 바꿔 본다. 기존 `tab=recurring` 링크는 지출을 연다. */
export function RecurringKindTabs({ activeKind }: { activeKind: RecurringKind }) {
  const router = useAppRouter();
  const isNavigationPending = useNavigationPending();
  const searchParams = useSearchParams();

  const handleChange = (kind: RecurringKind) => {
    if (isNavigationPending || kind === activeKind) return;
    const params = new URLSearchParams(searchParams.toString());
    params.set("tab", "recurring");
    if (kind === "income") params.set("kind", "income");
    else params.delete("kind");
    router.push(`/transactions?${params.toString()}`);
  };

  return (
    <div role="tablist" aria-label="정기 등록 종류" className="flex gap-2">
      {KINDS.map((kind) => (
        <button
          key={kind.id}
          type="button"
          role="tab"
          aria-selected={activeKind === kind.id}
          disabled={isNavigationPending}
          onClick={() => handleChange(kind.id)}
          className={cn(
            "min-h-11 rounded-full border px-4 text-sm font-semibold transition-colors",
            activeKind === kind.id
              ? "border-fg bg-bg-elev text-fg"
              : "border-border text-fg-muted hover:text-fg",
          )}
        >
          {kind.label}
        </button>
      ))}
    </div>
  );
}
