import { z } from "zod";
import type { AddedPaymentMethod, PaymentMethod } from "@/types/payment-method";
import { uuidString } from "./common";

/** 결제수단 응답 스키마 (ADR-F42). 백엔드 `PaymentMethodResponse`, `AddPaymentMethodResponse` 와 맞춘다. */

export const paymentMethodResponseSchema = z.object({
  uuid: uuidString,
  name: z.string(),
}) satisfies z.ZodType<PaymentMethod>;

export const paymentMethodListResponseSchema = z.array(paymentMethodResponseSchema);

export const addedPaymentMethodResponseSchema = paymentMethodResponseSchema.extend({
  created: z.boolean(),
}) satisfies z.ZodType<AddedPaymentMethod>;
