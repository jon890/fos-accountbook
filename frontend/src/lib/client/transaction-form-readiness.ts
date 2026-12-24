import { DAY_OF_MONTH_MESSAGE, PAY_MONTHS_MESSAGE } from "@/lib/schemas/recurring-expense";
import { INCOME_DAY_OF_MONTH_MESSAGE } from "@/lib/schemas/recurring-income";
import type { TransactionType } from "@/types/transaction";

export type MissingTransactionField =
  | "amount"
  | "refundAmount"
  | "refundedOn"
  | "category"
  | "date"
  | "name"
  | "payMonths"
  | "dayOfMonth"
  | "incomeDayOfMonth"
  | "paymentMethod";

// 저장 버튼 위 안내 문구. 등록과 수정 창이 함께 쓴다 (ADR-F40).
export const MISSING_FIELD_MESSAGE: Record<MissingTransactionField, string> = {
  amount: "금액을 입력해 주세요",
  refundAmount: "환급액은 결제 금액보다 클 수 없어요",
  refundedOn: "환급받은 날짜를 골라 주세요",
  category: "카테고리를 골라 주세요",
  date: "날짜를 골라 주세요",
  name: "이름을 입력해 주세요",
  payMonths: PAY_MONTHS_MESSAGE,
  dayOfMonth: DAY_OF_MONTH_MESSAGE,
  incomeDayOfMonth: INCOME_DAY_OF_MONTH_MESSAGE,
  paymentMethod: "새 결제수단을 추가하거나 적은 이름을 지워 주세요",
};

interface TransactionFormReadinessInput {
  type: TransactionType;
  amount: number;
  categoryUuid: string | null;
  date: string;
  name: string;
  dayOfMonth: number | undefined;
  /** 정기 지출의 납부하는 달. 다른 종류에서는 보지 않는다 */
  payMonths?: readonly number[];
  /** 정기 등록의 종류. 생략하면 지출이다 */
  recurringKind?: "expense" | "income";
  /** 정기 등록의 말일 선택 */
  lastDay?: boolean;
  /** 지출의 환급액. 환급 칸이 없는 종류에서는 보지 않는다 */
  refundAmount?: number;
  refundedOn?: string;
  /** 적어 두고 아직 추가하지 않은 결제수단 이름. 그대로 저장하면 적은 이름이 사라진다 */
  newPaymentMethodName?: string;
}

export function getMissingField({
  type,
  amount,
  categoryUuid,
  date,
  name,
  dayOfMonth,
  payMonths = [],
  recurringKind = "expense",
  lastDay = false,
  refundAmount = 0,
  refundedOn = "",
  newPaymentMethodName = "",
}: TransactionFormReadinessInput): MissingTransactionField | null {
  if (!Number.isFinite(amount) || amount <= 0) {
    return "amount";
  }

  if (type === "expense" && refundAmount > 0) {
    if (refundAmount > amount) return "refundAmount";
    if (!refundedOn) return "refundedOn";
  }

  if (!categoryUuid) {
    return "category";
  }

  if (type !== "recurring") {
    if (!date) return "date";
    return type === "expense" && newPaymentMethodName.trim() ? "paymentMethod" : null;
  }

  if (!name.trim()) {
    return "name";
  }

  if (recurringKind === "expense" && payMonths.length === 0) {
    return "payMonths";
  }

  if (lastDay || isDayOfMonth(dayOfMonth)) return null;
  return recurringKind === "income" ? "incomeDayOfMonth" : "dayOfMonth";
}

function isDayOfMonth(day: number | undefined): boolean {
  return day !== undefined && Number.isInteger(day) && day >= 1 && day <= 31;
}
