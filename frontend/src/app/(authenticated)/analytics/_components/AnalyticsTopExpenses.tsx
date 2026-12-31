"use client";

import { getCategoryToneStyle } from "@/lib/utils/category-tone";
import { getNetAmount } from "@/lib/utils/net-amount";
import type { CategoryResponse } from "@/types/category";
import type { Expense } from "@/types/expense";
import { useMemo } from "react";

interface AnalyticsTopExpensesProps {
  expenses: Expense[];
  categories: CategoryResponse[];
  totalElements: number;
}

function formatAmount(amount: number) {
  return amount.toLocaleString("ko-KR");
}

export function AnalyticsTopExpenses({
  expenses,
  categories,
  totalElements,
}: AnalyticsTopExpensesProps) {
  const categoriesByUuid = useMemo(
    () => new Map(categories.map((category) => [category.uuid, category])),
    [categories],
  );
  const topExpenses = useMemo(
    () => [...expenses].sort((a, b) => getNetAmount(b) - getNetAmount(a)).slice(0, 5),
    [expenses],
  );

  if (topExpenses.length === 0) {
    return null;
  }

  const hasMoreExpenses = totalElements > expenses.length;

  return (
    <div className="workspace-panel workspace-padding">
      <div className="mb-3 flex items-center gap-2">
        <h2 className="workspace-section-title">지출 TOP 5</h2>
        {hasMoreExpenses && (
          <span className="text-xs text-fg-muted">최근 1000건 안에서 골랐어요</span>
        )}
      </div>
      <div className="divide-y divide-workspace-line">
        {topExpenses.map((expense, index) => {
          const category = categoriesByUuid.get(expense.categoryUuid);
          const categoryName = category?.name ?? "기타";
          const categoryIcon = category?.icon ?? "💸";
          const categoryToneStyle = getCategoryToneStyle(categoryName);

          return (
            <div key={expense.uuid} className="flex items-center gap-3 py-3 first:pt-0 last:pb-0">
              <span className="w-5 h-5 rounded-full bg-bg-muted text-[10px] font-bold text-fg-subtle flex items-center justify-center shrink-0">
                {index + 1}
              </span>
              <div
                className="w-8 h-8 rounded-xl flex items-center justify-center text-sm shrink-0"
                style={categoryToneStyle}
              >
                {categoryIcon}
              </div>
              <div className="flex-1 min-w-0">
                <p className="truncate text-sm font-semibold text-fg">
                  {expense.description || categoryName}
                </p>
                <p className="num text-xs text-workspace-muted">
                  {expense.description ? `${categoryName} · ` : ""}
                  {expense.date.split("T")[0]}
                </p>
              </div>
              <p className={`workspace-amount shrink-0 text-right text-sm ${getNetAmount(expense) === 0 ? "text-workspace-ink" : "text-workspace-danger"}`}>
                {getNetAmount(expense) === 0 ? "" : "-"}₩{formatAmount(getNetAmount(expense))}
              </p>
            </div>
          );
        })}
      </div>
    </div>
  );
}
