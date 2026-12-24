import { z } from "zod";

export const DAY_OF_MONTH_MESSAGE = "납부일을 1~31 중에서 입력해 주세요";
export const PAY_MONTHS_MESSAGE = "납부하는 달을 하나 이상 골라 주세요";

const recurringExpenseFields = z.object({
  name: z.string().trim().min(1, "이름은 필수입니다"),
  categoryUuid: z.string().uuid("카테고리를 선택해주세요"),
  amount: z.number().positive("금액은 0보다 커야 합니다"),
  dayOfMonth: z
    .number(DAY_OF_MONTH_MESSAGE)
    .int(DAY_OF_MONTH_MESSAGE)
    .min(1, DAY_OF_MONTH_MESSAGE)
    .max(31, DAY_OF_MONTH_MESSAGE)
    .optional(),
  lastDay: z.literal(true).optional(),
  payMonths: z
    .array(z.number().int().min(1).max(12), PAY_MONTHS_MESSAGE)
    .min(1, PAY_MONTHS_MESSAGE)
    .refine((months) => new Set(months).size === months.length, "납부하는 달이 겹칩니다"),
  recordMode: z.enum(["AUTO", "CONFIRM"], "기록 방식을 골라 주세요"),
});

interface PayDay {
  dayOfMonth?: number;
  lastDay?: true;
}

const hasOnePayDay = (value: PayDay) =>
  (value.lastDay === true) !== (value.dayOfMonth !== undefined);
const hasNoConflictingPayDay = (value: PayDay) =>
  !(value.lastDay && value.dayOfMonth !== undefined);

/** 납부일은 날짜와 말일 가운데 하나만 받는다. 백엔드도 함께 오면 거절한다. */
export const recurringExpenseSchema = recurringExpenseFields.refine(hasOnePayDay, {
  message: DAY_OF_MONTH_MESSAGE,
  path: ["dayOfMonth"],
});

/** 보낸 값만 바뀌므로 납부일이 없어도 된다. */
export const updateRecurringExpenseSchema = recurringExpenseFields
  .partial()
  .refine(hasNoConflictingPayDay, { message: DAY_OF_MONTH_MESSAGE, path: ["dayOfMonth"] });

export const recurringExpenseUuidSchema = z.string().uuid("잘못된 정기 지출입니다");

/** 정기 지출의 금액 규칙(0 초과, 정수 10자리, 소수 2자리). 날짜 범위는 백엔드가 판정한다. */
export const confirmRecurringExpenseSchema = z.object({
  yearMonth: z.string().regex(/^\d{4}-(0[1-9]|1[0-2])$/, "납부하는 달이 올바르지 않습니다"),
  amount: z
    .number("금액을 입력해 주세요")
    .positive("금액은 0보다 커야 합니다")
    .refine(
      (amount) => /^\d{1,10}(\.\d{1,2})?$/.test(String(amount)),
      "금액은 정수 10자리, 소수 2자리까지 입력할 수 있습니다",
    ),
  date: z.iso.date("날짜를 골라 주세요"),
});
