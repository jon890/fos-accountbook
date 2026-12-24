/**
 * 결제수단 추가 Server Action
 */

"use server";

import { successResult, type ActionResult } from "@/lib/errors";
import { requireAuth } from "@/lib/server/auth/auth-helpers";
import { requireScreenFamily } from "@/lib/server/auth/screen-family";
import { createPaymentMethod } from "@/services/payment-method/payment-method-service";
import type { AddedPaymentMethod } from "@/types/payment-method";
import {
  parsePaymentMethodName,
  revalidatePaymentMethodPaths,
  toPaymentMethodFailure,
} from "./_helpers";

export async function createPaymentMethodAction(
  name: string,
  screenFamilyUuid: string,
): Promise<ActionResult<AddedPaymentMethod>> {
  try {
    await requireAuth();

    const validName = parsePaymentMethodName(name);

    const familyUuid = await requireScreenFamily(screenFamilyUuid);

    const added = await createPaymentMethod(familyUuid, validName);

    revalidatePaymentMethodPaths();

    return successResult(added);
  } catch (error) {
    return toPaymentMethodFailure(error, "결제수단 추가에 실패했습니다");
  }
}
