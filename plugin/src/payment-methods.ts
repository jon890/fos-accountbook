import { z } from "zod";
import {
  type AccountbookClient,
  namedItemsSchema,
  repeatableWriteOptions,
  responseData,
} from "./client.ts";
import { normalizeText } from "./screenshot-validation.ts";

// 공백을 정리한 뒤의 길이를 검사하는 가계부 서버의 규칙과 같다.
export const paymentMethodNameSchema = z.string().overwrite(normalizeText).min(1).max(50);

const addedSchema = z.object({ uuid: z.string().min(1), name: z.string(), created: z.boolean() });

/** 같은 이름인지 비교하는 값. 가계부 서버처럼 공백을 정리하고 대소문자를 구별하지 않는다. */
export function paymentMethodKey(name: string | null | undefined): string {
  return normalizeText(name ?? "").toLowerCase();
}

export async function listPaymentMethods(client: AccountbookClient, root: string) {
  return responseData(await client.request(`${root}/payment-methods`), namedItemsSchema);
}

/** 있는 이름이면 그것을 받고, 없으면 만든다. 다시 불러도 같은 결제수단이 온다. */
export async function addPaymentMethod(client: AccountbookClient, root: string, name: string) {
  return responseData(
    await client.request(`${root}/payment-methods`, "POST", { name }, repeatableWriteOptions),
    addedSchema,
  );
}
