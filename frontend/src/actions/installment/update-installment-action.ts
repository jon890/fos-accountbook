/**
 * 할부 수정 Server Action
 */

"use server";

import {
  handleActionError,
  successResult,
  type ActionResult,
} from "@/lib/errors";
import { requireAuth } from "@/lib/server/auth/auth-helpers";
import { requireScreenFamily } from "@/lib/server/auth/screen-family";
import { updateInstallment } from "@/services/installment/installment-service";
import type { Installment, InstallmentInput } from "@/types/installment";
import { revalidatePath } from "next/cache";
import { parseInstallmentInput, parseInstallmentUuid } from "./_helpers";

export async function updateInstallmentAction(
  installmentUuid: string,
  data: InstallmentInput,
  screenFamilyUuid: string,
): Promise<ActionResult<Installment>> {
  try {
    await requireAuth();

    const validUuid = parseInstallmentUuid(installmentUuid);
    const validData = parseInstallmentInput(data);

    const familyUuid = await requireScreenFamily(screenFamilyUuid);

    const installment = await updateInstallment(
      familyUuid,
      validUuid,
      validData,
    );

    revalidatePath("/transactions");

    return successResult(installment);
  } catch (error) {
    return handleActionError(error, "할부 수정에 실패했습니다");
  }
}
