/**
 * 결제수단 삭제 Server Action
 */

"use server";

import { ActionError, successResult, type ActionResult } from "@/lib/errors";
import {
  requireAuth,
  getSelectedFamilyUuid,
} from "@/lib/server/auth/auth-helpers";
import { deletePaymentMethod } from "@/services/payment-method/payment-method-service";
import {
  parsePaymentMethodUuid,
  revalidatePaymentMethodPaths,
  toPaymentMethodFailure,
} from "./_helpers";

export async function deletePaymentMethodAction(
  paymentMethodUuid: string,
): Promise<ActionResult<void>> {
  try {
    await requireAuth();

    const validUuid = parsePaymentMethodUuid(paymentMethodUuid);

    // 가족 권한 확인 패턴 A(docs/code-architecture.md): 세션에서 고른 가족만 쓴다
    const familyUuid = await getSelectedFamilyUuid();
    if (!familyUuid) {
      throw ActionError.familyNotSelected();
    }

    await deletePaymentMethod(familyUuid, validUuid);

    revalidatePaymentMethodPaths();

    return successResult(undefined);
  } catch (error) {
    return toPaymentMethodFailure(error, "결제수단 삭제에 실패했습니다");
  }
}
