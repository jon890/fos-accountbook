import { DAY_OF_MONTH_MESSAGE } from "@/lib/schemas/recurring-expense";
import { INCOME_DAY_OF_MONTH_MESSAGE } from "@/lib/schemas/recurring-income";
import type { TransactionType } from "@/types/transaction";

export type MissingTransactionField =
  | "amount"
  | "category"
  | "date"
  | "name"
  | "dayOfMonth"
  | "incomeDayOfMonth";

// 저장 버튼 위 안내 문구. 등록과 수정 창이 함께 쓴다 (ADR-F40).
export const MISSING_FIELD_MESSAGE: Record<MissingTransactionField, string> = {
  amount: "금액을 입력해 주세요",
  category: "카테고리를 골라 주세요",
  date: "날짜를 골라 주세요",
  name: "이름을 입력해 주세요",
  dayOfMonth: DAY_OF_MONTH_MESSAGE,
  incomeDayOfMonth: INCOME_DAY_OF_MONTH_MESSAGE,
};

interface TransactionFormReadinessInput {
  type: TransactionType;
  amount: number;
  categoryUuid: string | null;
  date: string;
  name: string;
  dayOfMonth: number | undefined;
  /** 정기 등록의 종류. 생략하면 지출이라 수정 창의 기존 호출은 그대로 동작한다. */
  recurringKind?: "expense" | "income";
  /** 정기 수입의 말일 선택 */
  lastDay?: boolean;
}

export function getMissingField({
  type,
  amount,
  categoryUuid,
  date,
  name,
  dayOfMonth,
  recurringKind = "expense",
  lastDay = false,
}: TransactionFormReadinessInput): MissingTransactionField | null {
  if (!Number.isFinite(amount) || amount <= 0) {
    return "amount";
  }

  if (!categoryUuid) {
    return "category";
  }

  if (type !== "recurring") {
    return date ? null : "date";
  }

  if (!name.trim()) {
    return "name";
  }

  if (recurringKind === "income") {
    if (lastDay) return null;
    return isDayInRange(dayOfMonth, 31) ? null : "incomeDayOfMonth";
  }

  if (
    !dayOfMonth ||
    !Number.isInteger(dayOfMonth) ||
    dayOfMonth < 1 ||
    dayOfMonth > 28
  ) {
    return "dayOfMonth";
  }

  return null;
}

function isDayInRange(day: number | undefined, max: number): boolean {
  return day !== undefined && Number.isInteger(day) && day >= 1 && day <= max;
}
