import { serverApiDelete, serverApiGet, serverApiPost, serverApiPut } from "@/lib/server/api/client";
import { ActionError } from "@/lib/errors";
import { getExpensesResponseSchema } from "@/lib/schemas/responses/transaction";
import type {
  CreateExpenseRequest,
  GetExpensesParams,
  GetExpensesResponse,
  UpdateExpenseRequest,
} from "@/types/expense";

export async function createExpense(
  familyUuid: string,
  data: {
    amount: number;
    description?: string;
    categoryId: string;
    date?: string;
    excludeFromBudget?: boolean;
    refundAmount?: number;
    refundedOn?: string;
    paymentMethodUuid?: string;
  }
): Promise<void> {
  // 날짜가 없으면 보내지 않는다. 백엔드가 한국 시간의 지금으로 채운다.
  // UTC 시각을 보내면 백엔드가 시간대를 버려 한국 시간 0시부터 9시까지 전날로 저장된다
  const requestBody: Omit<CreateExpenseRequest, "date"> &
    Partial<Pick<CreateExpenseRequest, "date">> = {
    categoryUuid: data.categoryId,
    amount: data.amount,
    description: data.description,
  };
  if (data.date) requestBody.date = new Date(data.date).toISOString();
  if (data.excludeFromBudget !== undefined) {
    requestBody.excludeFromBudget = data.excludeFromBudget;
  }
  if (data.refundAmount !== undefined) requestBody.refundAmount = data.refundAmount;
  if (data.refundedOn) requestBody.refundedOn = data.refundedOn;
  if (data.paymentMethodUuid) requestBody.paymentMethodUuid = data.paymentMethodUuid;
  await serverApiPost<void>(`/families/${familyUuid}/expenses`, requestBody);
}

export async function getExpenses(
  familyUuid: string,
  params: Omit<GetExpensesParams, "familyUuid">
): Promise<GetExpensesResponse> {
  const { categoryId, paymentMethodId, startDate, endDate, page = 1, limit = 25 } = params;

  if (page < 1) {
    throw ActionError.invalidInput("page", page, "1 이상이어야 합니다");
  }
  if (limit < 1 || limit > 3000) {
    throw ActionError.invalidInput(
      "limit",
      limit,
      "1에서 3000 사이여야 합니다"
    );
  }

  let queryParams = `page=${page - 1}&size=${limit}`;
  if (categoryId) queryParams += `&categoryId=${categoryId}`;
  if (paymentMethodId) queryParams += `&paymentMethodId=${encodeURIComponent(paymentMethodId)}`;
  if (startDate) queryParams += `&startDate=${startDate}`;
  if (endDate) queryParams += `&endDate=${endDate}`;

  return serverApiGet<GetExpensesResponse>(
    `/families/${familyUuid}/expenses?${queryParams}`,
    { schema: getExpensesResponseSchema }
  );
}

export async function updateExpense(
  familyUuid: string,
  expenseUuid: string,
  data: {
    amount?: number;
    description?: string;
    categoryId?: string;
    date?: string;
    excludeFromBudget?: boolean;
    refundAmount?: number;
    refundedOn?: string;
    paymentMethodUuid?: string;
    clearPaymentMethod?: true;
  }
): Promise<void> {
  const updateData: UpdateExpenseRequest = {};

  if (data.categoryId) updateData.categoryUuid = data.categoryId;
  if (data.amount !== undefined) updateData.amount = data.amount;
  if (data.description !== undefined) updateData.description = data.description;
  if (data.date) updateData.date = new Date(data.date).toISOString();
  if (data.excludeFromBudget !== undefined) updateData.excludeFromBudget = data.excludeFromBudget;
  if (data.refundAmount !== undefined) updateData.refundAmount = data.refundAmount;
  if (data.refundedOn) updateData.refundedOn = data.refundedOn;
  if (data.paymentMethodUuid) updateData.paymentMethodUuid = data.paymentMethodUuid;
  if (data.clearPaymentMethod) updateData.clearPaymentMethod = true;

  await serverApiPut<void>(`/families/${familyUuid}/expenses/${expenseUuid}`, updateData);
}

export async function deleteExpense(
  familyUuid: string,
  expenseUuid: string
): Promise<void> {
  await serverApiDelete<void>(`/families/${familyUuid}/expenses/${expenseUuid}`);
}
