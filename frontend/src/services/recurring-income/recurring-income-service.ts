import {
  serverApiDelete,
  serverApiGet,
  serverApiPost,
  serverApiPut,
} from "@/lib/server/api/client";
import {
  getRecurringIncomesResponseSchema,
  recurringIncomeResponseSchema,
} from "@/lib/schemas/responses/recurring-income";
import type {
  CreateRecurringIncomeRequest,
  GetRecurringIncomesResponse,
  RecurringIncome,
  UpdateRecurringIncomeRequest,
} from "@/types/recurring-income";

/** month 를 빼면 백엔드가 한국 시간 이번 달로 조회한다. */
export async function getRecurringIncomes(
  familyUuid: string,
  month?: string
): Promise<GetRecurringIncomesResponse> {
  const query = month ? `?month=${encodeURIComponent(month)}` : "";
  return serverApiGet<GetRecurringIncomesResponse>(
    `/families/${familyUuid}/recurring-incomes${query}`,
    { schema: getRecurringIncomesResponseSchema }
  );
}

export async function createRecurringIncome(
  familyUuid: string,
  data: CreateRecurringIncomeRequest
): Promise<RecurringIncome> {
  return serverApiPost<RecurringIncome>(
    `/families/${familyUuid}/recurring-incomes`,
    data,
    { schema: recurringIncomeResponseSchema }
  );
}

export async function updateRecurringIncome(
  familyUuid: string,
  uuid: string,
  data: UpdateRecurringIncomeRequest
): Promise<RecurringIncome> {
  return serverApiPut<RecurringIncome>(
    `/families/${familyUuid}/recurring-incomes/${uuid}`,
    data,
    { schema: recurringIncomeResponseSchema }
  );
}

export async function endRecurringIncome(
  familyUuid: string,
  uuid: string
): Promise<void> {
  await serverApiDelete<void>(`/families/${familyUuid}/recurring-incomes/${uuid}`);
}
