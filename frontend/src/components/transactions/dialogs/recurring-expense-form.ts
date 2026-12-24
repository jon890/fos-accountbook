import { DAY_OF_MONTH_MESSAGE } from "@/lib/schemas/recurring-expense";
import type { z } from "zod";

/**
 * 정기 지출 폼의 값을 액션에 보낼 모양으로 바꿔 검증한다. 등록과 수정 창이 함께 쓴다.
 *
 * 납부하는 달, 납부일, 기록 방식은 폼에 실린 것만 담는다. 등록에서 빠졌으면 스키마가 거절하고, 수정에서 빠졌으면 바꾸지 않은 것이다.
 */
export function parseRecurringExpenseForm<Schema extends z.ZodType>(
  formData: FormData,
  schema: Schema,
):
  | { success: true; data: z.output<Schema> }
  | { success: false; errors: Record<string, string[]> } {
  const lastDay = formData.get("lastDay") === "true";
  const dayOfMonth = formData.get("dayOfMonth");
  const payMonths = formData.get("payMonths");
  const recordMode = formData.get("recordMode");

  if (!lastDay && dayOfMonth === "") {
    return { success: false, errors: { dayOfMonth: [DAY_OF_MONTH_MESSAGE] } };
  }

  const parsed = schema.safeParse({
    name: String(formData.get("name") ?? ""),
    categoryUuid: String(formData.get("categoryUuid") ?? ""),
    amount: Number(formData.get("amount")),
    ...(lastDay && { lastDay: true }),
    ...(!lastDay && dayOfMonth !== null && { dayOfMonth: Number(dayOfMonth) }),
    ...(payMonths !== null && {
      payMonths: payMonths === "" ? [] : String(payMonths).split(",").map(Number),
    }),
    ...(recordMode !== null && { recordMode }),
  });
  if (parsed.success) return { success: true, data: parsed.data };

  const errors: Record<string, string[]> = {};
  for (const issue of parsed.error.issues) {
    const key = String(issue.path[0] ?? "_form");
    (errors[key] ??= []).push(issue.message);
  }
  return { success: false, errors };
}
