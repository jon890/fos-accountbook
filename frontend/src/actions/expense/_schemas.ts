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
