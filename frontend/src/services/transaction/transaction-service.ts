import { groupByDate } from "@/lib/utils/group-by-date";
import { getNetAmount } from "@/lib/utils/net-amount";
import type { DateGroupWithTotal } from "@/types/transaction";

export function groupTransactionsWithTotal<T extends { date: string; amount: number; netAmount?: number }>(
  items: T[]
): DateGroupWithTotal<T>[] {
  const groups = groupByDate(items);
  return groups.map((g) => ({
    ...g,
    totalAmount: g.items.reduce((s, x) => s + Math.abs(getNetAmount(x)), 0),
  }));
}

/** 금액 필터 URL 값을 숫자로 바꾼다. 빈 값, 공백뿐인 값, 음수, 숫자가 아닌 값은 필터 없음이다. */
export function parseAmountFilter(value: string | undefined): number | undefined {
  const trimmed = value?.trim();
  if (!trimmed) return undefined;

  const parsed = Number(trimmed);
  return Number.isFinite(parsed) && parsed >= 0 ? parsed : undefined;
}

export function applyClientFilters<
  T extends { amount: number; netAmount?: number; description?: string | null }
>(
  items: T[],
  filters: {
    amountMin?: number;
    amountMax?: number;
    q?: string;
    categoryNameOf?: (item: T) => string | undefined;
  }
): T[] {
  const { amountMin, amountMax, q, categoryNameOf } = filters;
  const lowerQ = q?.trim().toLowerCase();

  return items.filter((item) => {
    const abs = Math.abs(getNetAmount(item));
    if (amountMin !== undefined && abs < amountMin) return false;
    if (amountMax !== undefined && abs > amountMax) return false;

    if (lowerQ) {
      const matchesDescription = (item.description ?? "")
        .toLowerCase()
        .includes(lowerQ);
      const matchesCategory = categoryNameOf?.(item)
        ?.toLowerCase()
        .includes(lowerQ);

      if (!matchesDescription && !matchesCategory) return false;
    }

    return true;
  });
}
