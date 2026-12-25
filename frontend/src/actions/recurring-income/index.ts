"use server";

import {
  ActionError,
  handleActionError,
  successResult,
  type ActionResult,
} from "@/lib/errors";
import {
  getSelectedFamilyUuid,
  requireAuth,
} from "@/lib/server/auth/auth-helpers";
import { requireScreenFamily } from "@/lib/server/auth/screen-family";
import {
  createRecurringIncome,
  endRecurringIncome,
  getRecurringIncomes,
  updateRecurringIncome,
} from "@/services/recurring-income/recurring-income-service";
import type {
  GetRecurringIncomesResponse,
  RecurringIncome,
} from "@/types/recurring-income";
import { revalidatePath } from "next/cache";
import {
  recurringIncomeSchema,
  recurringIncomeUuidSchema,
  updateRecurringIncomeSchema,
} from "@/lib/schemas/recurring-income";
import { z } from "zod";

/**
 * 조회와 종료가 쓰는 고른 가족. 화면의 가족과 대조하지 않는다.
 * 조회는 저장하지 않고, 종료는 UUID 로 고른 설정이 이 가족의 것이 아니면 백엔드가 거절한다 (저장소 루트의 docs/features/family-switch-race/design.md).
 */
async function requireSelectedFamily(): Promise<string> {
  const familyUuid = await getSelectedFamilyUuid();
  if (!familyUuid) throw ActionError.familyNotSelected();
  return familyUuid;
}

function invalid(field: string, value: unknown, error: z.ZodError) {
  return ActionError.invalidInput(
    field,
    value,
    error.issues.map((issue) => issue.message).join(", ")
  ).toFailureResult();
}

function revalidateRecurringPages() {
  revalidatePath("/transactions");
  revalidatePath("/analytics");
}

const monthSchema = z.string().regex(/^\d{4}-(0[1-9]|1[0-2])$/, "조회 월은 YYYY-MM 형식이어야 합니다");

export async function getRecurringIncomesAction(
  month?: string
): Promise<ActionResult<GetRecurringIncomesResponse>> {
  try {
    await requireAuth();
    const familyUuid = await requireSelectedFamily();
    if (month !== undefined) {
      const parsed = monthSchema.safeParse(month);
      if (!parsed.success) return invalid("month", month, parsed.error);
    }
    return successResult(await getRecurringIncomes(familyUuid, month));
  } catch (error) {
    return handleActionError(error, "정기 수입 조회에 실패했습니다");
  }
}

export async function createRecurringIncomeAction(
  data: unknown,
  screenFamilyUuid: string
): Promise<ActionResult<RecurringIncome>> {
  try {
    await requireAuth();
    const familyUuid = await requireScreenFamily(screenFamilyUuid);
    const parsed = recurringIncomeSchema.safeParse(data);
    if (!parsed.success) return invalid("recurringIncome", data, parsed.error);

    const result = await createRecurringIncome(familyUuid, parsed.data);
    revalidateRecurringPages();
    return successResult(result);
  } catch (error) {
    return handleActionError(error, "정기 수입 등록에 실패했습니다");
  }
}

export async function updateRecurringIncomeAction(
  uuid: string,
  data: unknown,
  screenFamilyUuid: string
): Promise<ActionResult<RecurringIncome>> {
  try {
    await requireAuth();
    const familyUuid = await requireScreenFamily(screenFamilyUuid);
    const parsedUuid = recurringIncomeUuidSchema.safeParse(uuid);
    if (!parsedUuid.success) return invalid("uuid", uuid, parsedUuid.error);
    const parsed = updateRecurringIncomeSchema.safeParse(data);
    if (!parsed.success) return invalid("recurringIncome", data, parsed.error);

    const result = await updateRecurringIncome(familyUuid, parsedUuid.data, parsed.data);
    revalidateRecurringPages();
    return successResult(result);
  } catch (error) {
    return handleActionError(error, "정기 수입 수정에 실패했습니다");
  }
}

export async function endRecurringIncomeAction(
  uuid: string
): Promise<ActionResult<void>> {
  try {
    await requireAuth();
    const familyUuid = await requireSelectedFamily();
    const parsedUuid = recurringIncomeUuidSchema.safeParse(uuid);
    if (!parsedUuid.success) return invalid("uuid", uuid, parsedUuid.error);

    await endRecurringIncome(familyUuid, parsedUuid.data);
    revalidateRecurringPages();
    return successResult(undefined);
  } catch (error) {
    return handleActionError(error, "정기 수입 종료에 실패했습니다");
  }
}
