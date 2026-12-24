"use server";

import { toFormFailure, type WithErrorCode } from "@/actions/_form-state";
import { ActionError } from "@/lib/errors";
import { ServerApiError } from "@/lib/server/api/types";
import { requireAuth } from "@/lib/server/auth/auth-helpers";
import { requireScreenFamily } from "@/lib/server/auth/screen-family";
import { updateExpense } from "@/services/expense/expense-service";
import type { UpdateExpenseFormState } from "@/types/expense";
import { revalidateTransactionPaths } from "@/lib/server/revalidate-transaction-paths";
import {
  paymentMethodUuidSchema,
  pickRefundFields,
  readRefundFields,
  refundFieldsSchema,
  toRemovedPaymentMethodState,
} from "./_schemas";
import { z } from "zod";

// 지출 수정 스키마 (모든 필드가 선택적)
const updateExpenseSchema = z.object({
  expenseUuid: z.string().min(1, "지출 UUID는 필수입니다"),
  familyUuid: z.string().min(1, "가족 UUID는 필수입니다"),
  amount: z.number().positive("금액은 0보다 커야 합니다").optional(),
  description: z.string().optional(),
  categoryId: z.string().min(1, "카테고리를 선택해주세요").optional(),
  date: z.string().optional(),
  excludeFromBudget: z.boolean().optional(),
  ...refundFieldsSchema,
  paymentMethodUuid: paymentMethodUuidSchema,
  clearPaymentMethod: z.literal(true).optional(),
});

export async function updateExpenseAction(
  prevState: WithErrorCode<UpdateExpenseFormState>,
  formData: FormData
): Promise<WithErrorCode<UpdateExpenseFormState>> {
  try {
    await requireAuth();

    const rawData = {
      expenseUuid: formData.get("expenseUuid")?.toString(),
      familyUuid: formData.get("familyUuid")?.toString(),
      amount: formData.get("amount") ? Number(formData.get("amount")) : undefined,
      description: formData.get("description")?.toString(),
      categoryId: formData.get("categoryId")?.toString(),
      date: formData.get("date")?.toString(),
      excludeFromBudget:
        formData.has("excludeFromBudget")
          ? formData.get("excludeFromBudget") === "true"
          : undefined,
      ...readRefundFields(formData),
      paymentMethodUuid: formData.get("paymentMethodUuid")?.toString(),
      clearPaymentMethod: formData.get("clearPaymentMethod") === "true" ? true : undefined,
    };

    const validatedFields = updateExpenseSchema.safeParse(rawData);
    if (!validatedFields.success) {
      return {
        errors: validatedFields.error.flatten().fieldErrors,
        message: "입력값을 확인해주세요.",
        success: false,
      };
    }

    const { expenseUuid, familyUuid: screenFamilyUuid, amount, description, categoryId, date, excludeFromBudget } =
      validatedFields.data;
    const refund = pickRefundFields(validatedFields.data);
    const { paymentMethodUuid, clearPaymentMethod } = validatedFields.data;
    const paymentMethod = {
      ...(paymentMethodUuid === undefined ? {} : { paymentMethodUuid }),
      ...(clearPaymentMethod === undefined ? {} : { clearPaymentMethod }),
    };

    const familyUuid = await requireScreenFamily(screenFamilyUuid);

    const hasExpenseChanges =
      Boolean(categoryId) ||
      amount !== undefined ||
      description !== undefined ||
      Boolean(date) ||
      excludeFromBudget !== undefined ||
      Object.keys(refund).length > 0 ||
      Object.keys(paymentMethod).length > 0;

    if (!hasExpenseChanges) {
      return { success: false, message: "수정할 내용이 없습니다", errors: {} };
    }

    const expenseData = {
      amount,
      description,
      categoryId,
      date,
      ...(excludeFromBudget === undefined ? {} : { excludeFromBudget }),
      ...refund,
      ...paymentMethod,
    };

    await updateExpense(familyUuid, expenseUuid, expenseData);

    revalidateTransactionPaths();

    return { success: true, message: "지출이 수정되었습니다" };
  } catch (error) {
    if (error instanceof ActionError) {
      return { ...toFormFailure(error, error.message), errors: {} };
    }
    const removedPaymentMethod = toRemovedPaymentMethodState(error);
    if (removedPaymentMethod) return removedPaymentMethod;
    // 백엔드 400 은 사용자에게 보일 이유를 담는다. 창을 연 사이 바뀐 환급액보다 결제 금액이 작을 때가 그렇다
    if (error instanceof ServerApiError && error.status === 400) {
      return { success: false, message: error.message, errors: {} };
    }
    return {
      success: false,
      message: "지출 수정 중 오류가 발생했습니다. 다시 시도해주세요.",
      errors: {},
    };
  }
}
