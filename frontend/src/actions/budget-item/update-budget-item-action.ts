/**
 * 예산 항목 수정 Server Action
 */

"use server";

import {
  handleActionError,
  successResult,
  type ActionResult,
} from "@/lib/errors";
import { requireAuth } from "@/lib/server/auth/auth-helpers";
import { requireScreenFamily } from "@/lib/server/auth/screen-family";
import { updateBudgetItem } from "@/services/budget-item/budget-item-service";
import type { BudgetItem, BudgetItemInput } from "@/types/budget-item";
import { revalidatePath } from "next/cache";
import {
  parseBudgetItemInput,
  parseBudgetItemUuid,
  rethrowBudgetItemConflict,
} from "./_helpers";

export async function updateBudgetItemAction(
  budgetItemUuid: string,
  data: BudgetItemInput,
  screenFamilyUuid?: string,
): Promise<ActionResult<BudgetItem>> {
  try {
    await requireAuth();

    const validUuid = parseBudgetItemUuid(budgetItemUuid);
    const validData = parseBudgetItemInput(data);

    const familyUuid = await requireScreenFamily(screenFamilyUuid);

    const item = await updateBudgetItem(familyUuid, validUuid, validData).catch(
      rethrowBudgetItemConflict,
    );

    revalidatePath("/budget");
    revalidatePath("/calendar");
    revalidatePath("/analytics");

    return successResult(item);
  } catch (error) {
    return handleActionError(error, "예산 항목 수정에 실패했습니다");
  }
}
