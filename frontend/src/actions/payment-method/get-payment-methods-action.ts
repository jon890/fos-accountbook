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

    // 가족 권한 확인 패턴 A(docs/code-architecture.md): 세션에서 고른 가족만 쓴다
    const familyUuid = await getSelectedFamilyUuid();
    if (!familyUuid) {
      throw ActionError.familyNotSelected();
    }

    return successResult(await getPaymentMethods(familyUuid));
  } catch (error) {
    return handleActionError(error, "결제수단을 불러오는데 실패했습니다");
  }
}
