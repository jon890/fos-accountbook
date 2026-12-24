import type { CategoryInfo } from "@/types/common";

/** AUTO 는 정해 둔 금액으로 자동 기록, CONFIRM 은 확인하고 기록 */
export type RecurringExpenseRecordMode = "AUTO" | "CONFIRM";

/** 조회한 달의 납부 상태. 백엔드가 판정하고 화면은 문구만 붙인다 */
export type RecurringExpenseMonthStatus =
  | "NOT_DUE"
  | "RECORDED"
  | "NOT_APPLIED"
  | "PENDING"
  | "SCHEDULED"
  | "MISSED";

/** 납부하는 달과 날짜. 없는 날짜는 백엔드가 그달 말일로 본다 */
export interface RecurringExpenseSchedule {
  dayOfMonth: number; // 1~31. 말일이면 31 이고 lastDay 로 구분한다
  lastDay: boolean;
  payMonths: number[]; // 1~12 오름차순
}

export interface RecurringExpense extends RecurringExpenseSchedule {
  uuid: string;
  familyUuid: string;
  categoryUuid: string;
  category: CategoryInfo | null;
  name: string;
  amount: number;
  recordMode: RecurringExpenseRecordMode;
  dueDate: string | null; // 조회한 달의 예정일(YYYY-MM-DD). 내지 않는 달이면 null
  monthStatus: RecurringExpenseMonthStatus;
  status: "ACTIVE" | "ENDED";
  createdAt: string;
  updatedAt: string;
}

/** 사용자가 확인해야 기록되는 납부 건. 조회한 달과 관계없이 오늘 기준이다 */
export interface PendingConfirmation {
  recurringExpenseUuid: string;
  name: string;
  amount: number; // 설정 금액
  categoryUuid: string;
  category: CategoryInfo | null;
  yearMonth: string; // 납부 달(YYYY-MM)
  dueDate: string; // YYYY-MM-DD
}

export interface GetRecurringExpensesResponse {
  totalMonthlyAmount: number; // 조회한 달에 내는 항목의 설정 금액 합계
  items: RecurringExpense[];
  pendingConfirmations: PendingConfirmation[];
}

/** 말일이면 lastDay 만, 아니면 dayOfMonth 만 보낸다. 둘을 함께 보내면 백엔드가 거절한다 */
export interface CreateRecurringExpenseRequest {
  name: string;
  categoryUuid: string;
  amount: number;
  dayOfMonth?: number;
  lastDay?: true;
  payMonths: number[];
  recordMode: RecurringExpenseRecordMode;
}

/** 보내지 않은 값은 유지된다 */
export type UpdateRecurringExpenseRequest = Partial<CreateRecurringExpenseRequest>;

export interface ConfirmRecurringExpenseRequest {
  yearMonth: string;
  amount: number;
  date: string;
}
