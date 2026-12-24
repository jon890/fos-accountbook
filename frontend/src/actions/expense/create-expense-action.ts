/**
 * 지출 생성 Server Action
 */

"use server";

import { toFormFailure, type WithErrorCode } from "@/actions/_form-state";
import { requireAuth } from "@/lib/server/auth/auth-helpers";
import { requireScreenFamily } from "@/lib/server/auth/screen-family";
import { createExpense } from "@/services/expense/expense-service";
import type { CreateExpenseFormState } from "@/types/expense";
import { revalidateTransactionPaths } from "@/lib/server/revalidate-transaction-paths";
import {
  paymentMethodUuidSchema,
  pickRefundFields,
  readRefundFields,
  refundFieldsSchema,
  toRemovedPaymentMethodState,
} from "./_schemas";
import { z } from "zod";

// 지출 생성 스키마
const createExpenseSchema = z.object({
  amount: z.number().positive("금액은 0보다 커야 합니다"),
  description: z.string().optional(),
  categoryId: z.string().min(1, "카테고리를 선택해주세요"),
  date: z.string().optional(),
  excludeFromBudget: z.boolean().optional(),
  ...refundFieldsSchema,
  paymentMethodUuid: paymentMethodUuidSchema,
});

export async function createExpenseAction(
  prevState: WithErrorCode<CreateExpenseFormState>,
  formData: FormData
): Promise<WithErrorCode<CreateExpenseFormState>> {
  try {
    await requireAuth();

    const familyUuid = await requireScreenFamily(
      formData.get("familyUuid")?.toString() ?? ""
    );

    const rawData = {
      amount: Number(formData.get("amount")),
      description: formData.get("description")?.toString(),
      categoryId: formData.get("categoryId")?.toString(),
      date: formData.get("date")?.toString(),
      excludeFromBudget:
        formData.has("excludeFromBudget")
          ? formData.get("excludeFromBudget") === "true"
          : undefined,
      ...readRefundFields(formData),
      paymentMethodUuid: formData.get("paymentMethodUuid")?.toString(),
    };

    const validatedFields = createExpenseSchema.safeParse(rawData);
    if (!validatedFields.success) {
      return {
        errors: validatedFields.error.flatten().fieldErrors,
        message: "입력값을 확인해주세요.",
        success: false,
      };
    }

    const expenseData = {
      amount: validatedFields.data.amount,
      description: validatedFields.data.description,
      categoryId: validatedFields.data.categoryId,
      date: validatedFields.data.date,
      ...(validatedFields.data.excludeFromBudget === undefined
        ? {}
        : { excludeFromBudget: validatedFields.data.excludeFromBudget }),
      ...pickRefundFields(validatedFields.data),
      ...(validatedFields.data.paymentMethodUuid === undefined
        ? {}
        : { paymentMethodUuid: validatedFields.data.paymentMethodUuid }),
    };

    await createExpense(familyUuid, expenseData);

    revalidateTransactionPaths();

    return {
      message: "지출이 성공적으로 추가되었습니다.",
      success: true,
    };
  } catch (error) {
    return (
      toRemovedPaymentMethodState(error) ??
      toFormFailure(error, "지출 추가에 실패했습니다. 다시 시도해주세요.")
    );
  }
}
