import { serverApiDelete, serverApiGet, serverApiPost, serverApiPut } from "@/lib/server/api/client";
import type {
  CreateIncomeRequest,
  GetIncomesParams,
  GetIncomesResponse,
} from "@/types/income";
import { ActionError } from "@/lib/errors";
import { getIncomesResponseSchema } from "@/lib/schemas/responses/transaction";

export async function createIncome(
  familyUuid: string,
  data: {
    amount: number;
    description?: string;
    categoryId: string;
    date?: string;
  }
): Promise<void> {
  // 날짜가 없으면 보내지 않는다. 백엔드가 한국 시간의 지금으로 채운다.
  // UTC 시각을 보내면 백엔드가 시간대를 버려 한국 시간 0시부터 9시까지 전날로 저장된다
  const requestBody: Omit<CreateIncomeRequest, "date"> &
    Partial<Pick<CreateIncomeRequest, "date">> = {
    categoryUuid: data.categoryId,
    amount: data.amount,
    description: data.description,
  };
  if (data.date) requestBody.date = new Date(data.date).toISOString();
  await serverApiPost<void>(`/families/${familyUuid}/incomes`, requestBody);
}

export async function getIncomes(
  familyUuid: string,
  params: Omit<GetIncomesParams, "familyUuid">
): Promise<GetIncomesResponse> {
  const limit = params.limit ?? 25;
  if (limit < 1 || limit > 3000) {
    throw ActionError.invalidInput("limit", limit, "1에서 3000 사이여야 합니다");
  }

  const queryParams = new URLSearchParams();
  if (params.categoryId) queryParams.set("categoryUuid", params.categoryId);
  if (params.startDate) queryParams.set("startDate", params.startDate);
  if (params.endDate) queryParams.set("endDate", params.endDate);
  queryParams.set("page", String((params.page || 1) - 1));
  queryParams.set("size", String(limit));

  const queryString = queryParams.toString();
  const endpoint = `/families/${familyUuid}/incomes${
    queryString ? `?${queryString}` : ""
  }`;

  return serverApiGet<GetIncomesResponse>(endpoint, {
    schema: getIncomesResponseSchema,
  });
}

export async function updateIncome(
  familyUuid: string,
  incomeUuid: string,
  data: {
    amount?: number;
    description?: string;
    categoryId?: string;
    date?: string;
  }
): Promise<void> {
  const updateData: {
    categoryUuid?: string;
    amount?: number;
    description?: string;
    date?: string;
  } = {};

  if (data.categoryId) updateData.categoryUuid = data.categoryId;
  if (data.amount !== undefined) updateData.amount = data.amount;
  if (data.description !== undefined) updateData.description = data.description;
  if (data.date) updateData.date = new Date(data.date).toISOString();

  await serverApiPut<void>(`/families/${familyUuid}/incomes/${incomeUuid}`, updateData);
}

export async function deleteIncome(
  familyUuid: string,
  incomeUuid: string
): Promise<void> {
  await serverApiDelete<void>(`/families/${familyUuid}/incomes/${incomeUuid}`);
}
