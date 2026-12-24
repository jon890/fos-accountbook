import { z } from "zod";

export const PAYMENT_METHOD_NAME_MAX_LENGTH = 50;

/** 결제수단 이름. 백엔드와 같이 연속 공백을 하나로 줄이고 앞뒤 공백을 뺀 뒤 길이를 본다 */
export const paymentMethodNameSchema = z
  .string()
  .transform((value) => value.replace(/[\s\p{Z}]+/gu, " ").trim())
  .pipe(
    z
      .string()
      .min(1, "결제수단 이름을 입력해 주세요")
      .max(
        PAYMENT_METHOD_NAME_MAX_LENGTH,
        `결제수단 이름은 ${PAYMENT_METHOD_NAME_MAX_LENGTH}자까지 쓸 수 있어요`,
      ),
  );
