import { ErrorCode } from "@/lib/errors";
import { businessError } from "@/lib/errors/action-error";
import { ServerApiError } from "@/lib/server/api/types";
import { z } from "zod";

/** 지출 등록과 수정이 함께 쓰는 환급 입력. 결제 금액보다 큰지는 백엔드가 저장된 값까지 보고 정한다. */
export const refundFieldsSchema = {
  refundAmount: z.number().min(0, "환급액은 0 이상이어야 합니다").optional(),
  refundedOn: z.iso.date("환급받은 날짜를 확인해주세요").optional(),
};

export function readRefundFields(formData: FormData) {
  return {
    refundAmount: formData.has("refundAmount")
      ? Number(formData.get("refundAmount"))
      : undefined,
    refundedOn: formData.get("refundedOn")?.toString(),
  };
}

/** 화면이 보내지 않은 환급 값은 요청에도 넣지 않는다. 백엔드는 없는 값을 저장된 그대로 둔다. */
export function pickRefundFields(data: { refundAmount?: number; refundedOn?: string }) {
  return {
    ...(data.refundAmount === undefined ? {} : { refundAmount: data.refundAmount }),
    ...(data.refundedOn === undefined ? {} : { refundedOn: data.refundedOn }),
  };
}

/** 지출 등록과 수정이 함께 쓰는 결제수단. 고르지 않아도 저장한다. */
export const paymentMethodUuidSchema = z
  .string()
  .uuid("결제수단을 다시 골라 주세요")
  .optional();

const REMOVED_PAYMENT_METHOD_MESSAGE =
  "고른 결제수단이 삭제됐어요. 다른 결제수단을 골라 주세요";

/** 창을 연 사이 다른 사람이 고른 결제수단을 삭제해 백엔드가 거절한 실패면 폼 상태를, 아니면 null 을 준다. */
export function toRemovedPaymentMethodState(error: unknown) {
  if (!(error instanceof ServerApiError)) return null;
  if (businessError(error.errorData)?.code !== ErrorCode.PAYMENT_METHOD_NOT_FOUND) return null;

  return {
    success: false,
    message: REMOVED_PAYMENT_METHOD_MESSAGE,
    errors: { paymentMethodUuid: [REMOVED_PAYMENT_METHOD_MESSAGE] },
  };
}
