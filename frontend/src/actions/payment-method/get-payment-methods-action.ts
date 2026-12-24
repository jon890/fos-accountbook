/**
 * 결제수단 목록 조회 Server Action
 */

"use server";

import {
  ActionError,
  handleActionError,
  successResult,
  type ActionResult,
} from "@/lib/errors";
import {
  requireAuth,
  getSelectedFamilyUuid,
} from "@/lib/server/auth/auth-helpers";
import { getPaymentMethods } from "@/services/payment-method/payment-method-service";
import type { PaymentMethod } from "@/types/payment-method";

export async function getPaymentMethodsAction(): Promise<
  ActionResult<PaymentMethod[]>
> {
  try {
    await requireAuth();

    // ADR-F25 패턴 A: Single-family — 세션의 가족만 쓴다
    const familyUuid = await getSelectedFamilyUuid();
    if (!familyUuid) {
      throw ActionError.familyNotSelected();
    }

    return successResult(await getPaymentMethods(familyUuid));
  } catch (error) {
    return handleActionError(error, "결제수단을 불러오는데 실패했습니다");
  }
}
