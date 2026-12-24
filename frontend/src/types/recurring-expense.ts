import type { CategoryInfo } from "@/types/common";

export interface RecurringExpense {
  uuid: string;
  familyUuid: string;
  categoryUuid: string;
  category: CategoryInfo | null;
  name: string;
  amount: number;
  dayOfMonth: number; // 1~28
  status: "ACTIVE" | "ENDED";
  generatedThisMonth: boolean; // 조회한 달의 지출을 이미 만들었는지
  createdAt: string;
  updatedAt: string;
}

export interface GetRecurringExpensesResponse {
  totalMonthlyAmount: number;
  items: RecurringExpense[];
}

export interface CreateRecurringExpenseRequest {
  name: string;
  categoryUuid: string;
  amount: number;
  dayOfMonth: number; // 1~28. 29~31 은 백엔드가 받지 않는다
}

export interface UpdateRecurringExpenseRequest {
  name?: string;
  categoryUuid?: string;
  amount?: number;
  dayOfMonth?: number;
}
