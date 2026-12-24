/**
 * 결제수단 이름 변경 Server Action
 */

"use server";

import { successResult, type ActionResult } from "@/lib/errors";
import { requireAuth } from "@/lib/server/auth/auth-helpers";
import { requireScreenFamily } from "@/lib/server/auth/screen-family";
import { updatePaymentMethod } from "@/services/payment-method/payment-method-service";
import type { PaymentMethod } from "@/types/payment-method";
import {
  parsePaymentMethodName,
  parsePaymentMethodUuid,
  revalidatePaymentMethodPaths,
  toPaymentMethodFailure,
} from "./_helpers";

export async function updatePaymentMethodAction(
  paymentMethodUuid: string,
  name: string,
  screenFamilyUuid: string,
): Promise<ActionResult<PaymentMethod>> {
  try {
    await requireAuth();

    const validUuid = parsePaymentMethodUuid(paymentMethodUuid);
    const validName = parsePaymentMethodName(name);

    const familyUuid = await requireScreenFamily(screenFamilyUuid);

    const updated = await updatePaymentMethod(familyUuid, validUuid, validName);

    revalidatePaymentMethodPaths();

    return successResult(updated);
  } catch (error) {
    return toPaymentMethodFailure(error, "결제수단 이름을 바꾸지 못했습니다");
  }
}
