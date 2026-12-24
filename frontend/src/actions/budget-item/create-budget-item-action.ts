/**
 * 예산 항목 생성 Server Action
 */

"use server";

import {
  handleActionError,
  successResult,
  type ActionResult,
} from "@/lib/errors";
import { requireAuth } from "@/lib/server/auth/auth-helpers";
import { requireScreenFamily } from "@/lib/server/auth/screen-family";
import { createBudgetItem } from "@/services/budget-item/budget-item-service";
import type { BudgetItem, BudgetItemInput } from "@/types/budget-item";
import { revalidatePath } from "next/cache";
import { parseBudgetItemInput, rethrowBudgetItemConflict } from "./_helpers";

export async function createBudgetItemAction(
  data: BudgetItemInput,
  screenFamilyUuid?: string,
): Promise<ActionResult<BudgetItem>> {
  try {
    await requireAuth();

    const validData = parseBudgetItemInput(data);

    const familyUuid = await requireScreenFamily(screenFamilyUuid);

    const item = await createBudgetItem(familyUuid, validData).catch(
      rethrowBudgetItemConflict,
    );

    revalidatePath("/budget");
    revalidatePath("/calendar");
    revalidatePath("/analytics");

    return successResult(item);
  } catch (error) {
    return handleActionError(error, "예산 항목 생성에 실패했습니다");
  }
}
