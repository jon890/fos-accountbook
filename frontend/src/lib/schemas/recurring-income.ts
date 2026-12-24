import { z } from "zod";

export const INCOME_DAY_OF_MONTH_MESSAGE = "기록일을 1~31 중에서 입력해 주세요";

/** 정기 수입의 기록일. 1~31일이나 말일을 받고, 없는 날짜는 백엔드가 그달 말일로 본다. */
export const recurringIncomeScheduleSchema = z.discriminatedUnion("kind", [
  z.object({
    kind: z.literal("DAY_OF_MONTH"),
    dayOfMonth: z
      .number(INCOME_DAY_OF_MONTH_MESSAGE)
      .int(INCOME_DAY_OF_MONTH_MESSAGE)
      .min(1, INCOME_DAY_OF_MONTH_MESSAGE)
      .max(31, INCOME_DAY_OF_MONTH_MESSAGE),
  }),
  // 말일에는 일자를 보내지 않는다. 백엔드도 일자가 오면 거절한다.
  z.object({ kind: z.literal("LAST_DAY") }).strict(),
]);

export const recurringIncomeSchema = z.object({
  name: z.string().trim().min(1, "이름은 필수입니다").max(100, "이름은 100자 이하여야 합니다"),
  amount: z.number().positive("금액은 0보다 커야 합니다"),
  categoryUuid: z.string().uuid("카테고리를 선택해주세요"),
  schedule: recurringIncomeScheduleSchema,
});

export const updateRecurringIncomeSchema = recurringIncomeSchema.partial();

export const recurringIncomeUuidSchema = z.string().uuid("잘못된 정기 수입입니다");
