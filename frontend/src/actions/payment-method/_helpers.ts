import {
  ActionError,
  ErrorCode,
  handleActionError,
  type ActionResult,
} from "@/lib/errors";
import { businessError } from "@/lib/errors/action-error";
import { paymentMethodNameSchema } from "@/lib/schemas/payment-method";
import { ServerApiError } from "@/lib/server/api/types";
import { revalidateTransactionPaths } from "@/lib/server/revalidate-transaction-paths";
import { revalidatePath } from "next/cache";
import { z } from "zod";

const paymentMethodUuidSchema = z.string().uuid();

/** 이름의 공백을 정리하고 길이를 검증한다. 실패하면 화면에 그대로 보일 문구로 ActionError(C001) 를 던진다. */
export function parsePaymentMethodName(name: string): string {
  const result = paymentMethodNameSchema.safeParse(name);
  if (result.success) return result.data;

  throw new ActionError(ErrorCode.INVALID_INPUT, result.error.issues[0]?.message);
}

/** API 경로에 들어가는 결제수단 UUID 의 형식을 검증한다. */
export function parsePaymentMethodUuid(paymentMethodUuid: string): string {
  if (!paymentMethodUuidSchema.safeParse(paymentMethodUuid).success) {
    throw ActionError.invalidInput(
      "paymentMethodUuid",
      paymentMethodUuid,
      "UUID 형식이 올바르지 않습니다",
    );
  }
  return paymentMethodUuid;
}

/** 이름은 지출 내역에도 보이므로 거래를 보이는 화면도 다시 그린다. */
export function revalidatePaymentMethodPaths(): void {
  revalidatePath("/payment-methods");
  revalidateTransactionPaths();
}

/**
 * 같은 이름(PM002)과 이미 삭제된 결제수단(PM001)은 백엔드가 준 이유를 그대로 보인다.
 * 공통 처리는 400 의 문구만 전달해 이 둘을 기본 문구로 바꾼다.
 */
export function toPaymentMethodFailure(
  error: unknown,
  defaultMessage: string,
): ActionResult<never> {
  if (error instanceof ServerApiError) {
    const business = businessError(error.errorData);
    if (
      business?.code === ErrorCode.PAYMENT_METHOD_NOT_FOUND ||
      business?.code === ErrorCode.PAYMENT_METHOD_NAME_DUPLICATED
    ) {
      return new ActionError(business.code, business.message).toFailureResult();
    }
  }
  return handleActionError(error, defaultMessage);
}
