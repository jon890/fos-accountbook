import { z } from "zod";
import type {
  GetRecurringIncomesResponse,
  RecurringIncome,
} from "@/types/recurring-income";
import { uuidString } from "./common";
import { categoryInfoSchema } from "./transaction";

/**
 * 반복 수입 응답 스키마 (ADR-F42)
 *
 * 백엔드 `RecurringIncomeResponse`, `GetRecurringIncomesResponse` 와 맞춘다.
 * 말일 일정은 `dayOfMonth` 가 null 이다. 금액은 `BigDecimal` 이 JSON 숫자로 직렬화된 값이다.
 */

const scheduleSchema = z.union([
  z.object({ kind: z.literal("DAY_OF_MONTH"), dayOfMonth: z.number().int() }),
  z.object({ kind: z.literal("LAST_DAY"), dayOfMonth: z.null().optional() }),
]);

export const recurringIncomeResponseSchema = z.object({
  uuid: uuidString,
  name: z.string(),
  amount: z.number(),
  categoryUuid: uuidString,
  category: categoryInfoSchema.nullable(),
  schedule: scheduleSchema,
  processedForMonth: z.boolean(),
}) satisfies z.ZodType<RecurringIncome>;

export const getRecurringIncomesResponseSchema = z.object({
  items: z.array(recurringIncomeResponseSchema),
}) satisfies z.ZodType<GetRecurringIncomesResponse>;
