import type { CategoryInfo } from "@/types/common";

/** 매월 N일(1~31) 또는 매월 말일. 없는 날짜는 그달 말일에 기록한다. */
export type RecurringIncomeSchedule =
  | { kind: "DAY_OF_MONTH"; dayOfMonth: number }
  | { kind: "LAST_DAY"; dayOfMonth?: null };

export interface RecurringIncome {
  uuid: string;
  name: string;
  amount: number;
  categoryUuid: string;
  category: CategoryInfo | null;
  schedule: RecurringIncomeSchedule;
  /** 조회한 달에 자동 기록을 처리했는지. 기록한 수입을 지워도 true 로 남는다. */
  processedForMonth: boolean;
}

export interface GetRecurringIncomesResponse {
  items: RecurringIncome[];
}

export interface CreateRecurringIncomeRequest {
  name: string;
  amount: number;
  categoryUuid: string;
  schedule: RecurringIncomeSchedule;
}

export type UpdateRecurringIncomeRequest = Partial<CreateRecurringIncomeRequest>;
