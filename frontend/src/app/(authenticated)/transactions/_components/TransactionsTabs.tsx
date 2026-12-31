"use client";

import { cn } from "@/lib/client/utils";
import { useSearchParams } from "next/navigation";
import { useAppRouter, useNavigationPending } from "@/lib/client/navigation";

export type TabType = "expenses" | "incomes" | "recurring" | "installments";

const TABS: { id: TabType; label: string }[] = [
  { id: "expenses", label: "지출" },
  { id: "incomes", label: "수입" },
  { id: "recurring", label: "정기 등록" },
  { id: "installments", label: "할부" },
];

interface TransactionsTabsProps {
  activeTab: TabType;
  onChange?: (tab: TabType) => void;
}

export function TransactionsTabs({ activeTab, onChange }: TransactionsTabsProps) {
  const router = useAppRouter();
  const isNavigationPending = useNavigationPending();
  const searchParams = useSearchParams();

  const handleTabChange = (tab: TabType) => {
    if (isNavigationPending) {
      return;
    }

    if (onChange) {
      onChange(tab);
      return;
    }
    const params = new URLSearchParams(searchParams.toString());
    params.set("tab", tab);
    params.delete("limit");
    // 정기 등록 안의 종류는 그 탭에서만 쓴다
    params.delete("kind");
    // 지출과 수입은 카테고리가 따로 있다. 남겨 두면 다른 탭의 목록이 비어 보인다
    params.delete("categoryId");
    // 결제수단은 지출에만 있다
    params.delete("paymentMethodId");
    router.push(`/transactions?${params.toString()}`);
  };

  return (
    <div
      role="tablist"
      aria-label="거래 내역 탭"
      className="flex border-b border-workspace-line"
    >
      {TABS.map((tab) => (
        <button
          key={tab.id}
          role="tab"
          aria-selected={activeTab === tab.id}
          disabled={isNavigationPending}
          onClick={() => handleTabChange(tab.id)}
          className={cn(
            "flex-1 min-h-11 border-b-2 border-transparent text-center text-sm font-semibold transition-colors",
            activeTab === tab.id
              ? "border-workspace-accent text-workspace-accent"
              : "text-workspace-muted hover:text-workspace-ink"
          )}
        >
          {tab.label}
        </button>
      ))}
    </div>
  );
}
