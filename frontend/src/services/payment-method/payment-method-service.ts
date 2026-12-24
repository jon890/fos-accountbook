import {
  serverApiDelete,
  serverApiGet,
  serverApiPost,
  serverApiPut,
} from "@/lib/server/api/client";
import {
  addedPaymentMethodResponseSchema,
  paymentMethodListResponseSchema,
  paymentMethodResponseSchema,
} from "@/lib/schemas/responses/payment-method";
import type { AddedPaymentMethod, PaymentMethod } from "@/types/payment-method";

export async function getPaymentMethods(
  familyUuid: string,
): Promise<PaymentMethod[]> {
  return serverApiGet(`/families/${familyUuid}/payment-methods`, {
    schema: paymentMethodListResponseSchema,
  });
}

export async function createPaymentMethod(
  familyUuid: string,
  name: string,
): Promise<AddedPaymentMethod> {
  return serverApiPost<AddedPaymentMethod>(
    `/families/${familyUuid}/payment-methods`,
    { name },
    { schema: addedPaymentMethodResponseSchema },
  );
}

export async function updatePaymentMethod(
  familyUuid: string,
  paymentMethodUuid: string,
  name: string,
): Promise<PaymentMethod> {
  return serverApiPut<PaymentMethod>(
    `/families/${familyUuid}/payment-methods/${paymentMethodUuid}`,
    { name },
    { schema: paymentMethodResponseSchema },
  );
}

export async function deletePaymentMethod(
  familyUuid: string,
  paymentMethodUuid: string,
): Promise<void> {
  await serverApiDelete(
    `/families/${familyUuid}/payment-methods/${paymentMethodUuid}`,
  );
}
