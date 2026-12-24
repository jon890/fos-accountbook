/**
 * 할부 등록 Server Action
 */

"use server";

import {
  handleActionError,
  successResult,
  type ActionResult,
} from "@/lib/errors";
import { requireAuth } from "@/lib/server/auth/auth-helpers";
import { requireScreenFamily } from "@/lib/server/auth/screen-family";
import { createInstallment } from "@/services/installment/installment-service";
import type { Installment, InstallmentInput } from "@/types/installment";
import { revalidatePath } from "next/cache";
import { parseInstallmentInput } from "./_helpers";

export async function createInstallmentAction(
  data: InstallmentInput,
  screenFamilyUuid: string,
): Promise<ActionResult<Installment>> {
  try {
    await requireAuth();

    const validData = parseInstallmentInput(data);

    const familyUuid = await requireScreenFamily(screenFamilyUuid);

    const installment = await createInstallment(familyUuid, validData);

    revalidatePath("/transactions");

    return successResult(installment);
  } catch (error) {
    return handleActionError(error, "할부 등록에 실패했습니다");
  }
}
