"use server";

import {
  ActionError,
  ErrorCode,
  handleActionError,
  successResult,
  type ActionResult,
} from "@/lib/errors";
import { businessError } from "@/lib/errors/action-error";
import { ServerApiError } from "@/lib/server/api/types";
import { revalidateTransactionPaths } from "@/lib/server/revalidate-transaction-paths";
import {
  requireAuth,
  getSelectedFamilyUuid,
} from "@/lib/server/auth/auth-helpers";
import { requireScreenFamily } from "@/lib/server/auth/screen-family";
import {
  confirmRecurringExpense,
  createRecurringExpense,
  updateRecurringExpense,
  deleteRecurringExpense,
  getRecurringExpenses,
  getRecurringExpensesMonthlyTotal,
} from "@/services/recurring-expense/recurring-expense-service";
import type {
  RecurringExpense,
  GetRecurringExpensesResponse,
} from "@/types/recurring-expense";
import { revalidatePath } from "next/cache";
import {
  confirmRecurringExpenseSchema,
  recurringExpenseUuidSchema,
  recurringExpenseSchema as createRecurringExpenseSchema,
  updateRecurringExpenseSchema,
} from "@/lib/schemas/recurring-expense";

export async function createRecurringExpenseAction(
  data: unknown,
  screenFamilyUuid: string
): Promise<ActionResult<RecurringExpense>> {
  try {
    await requireAuth();

    const familyUuid = await requireScreenFamily(screenFamilyUuid);

    const parsed = createRecurringExpenseSchema.safeParse(data);
    if (!parsed.success) {
      return ActionError.invalidInput(
        "recurringExpense",
        data,
        parsed.error.issues.map((e) => e.message).join(", ")
      ).toFailureResult();
    }

    const result = await createRecurringExpense(familyUuid, parsed.data);

    revalidatePath("/transactions");
    revalidatePath("/analytics");

    return successResult(result);
  } catch (error) {
    return handleActionError(error, "고정지출 등록에 실패했습니다");
  }
}

export async function updateRecurringExpenseAction(
  uuid: string,
  data: unknown,
  screenFamilyUuid: string
): Promise<ActionResult<RecurringExpense>> {
  try {
    await requireAuth();

    const familyUuid = await requireScreenFamily(screenFamilyUuid);

    if (!uuid) {
      throw ActionError.invalidInput("uuid", uuid, "필수 값입니다");
    }

    const parsed = updateRecurringExpenseSchema.safeParse(data);
    if (!parsed.success) {
      return ActionError.invalidInput(
        "recurringExpense",
        data,
        parsed.error.issues.map((e) => e.message).join(", ")
      ).toFailureResult();
    }

    const result = await updateRecurringExpense(familyUuid, uuid, parsed.data);

    revalidatePath("/transactions");
    revalidatePath("/analytics");

    return successResult(result);
  } catch (error) {
    return handleActionError(error, "고정지출 수정에 실패했습니다");
  }
}

/** 확인 대기 한 건을 확인한 금액과 날짜로 기록한다. */
export async function confirmRecurringExpenseAction(
  uuid: string,
  data: unknown,
  screenFamilyUuid: string
): Promise<ActionResult<void>> {
  try {
    await requireAuth();

    const familyUuid = await requireScreenFamily(screenFamilyUuid);

    const parsedUuid = recurringExpenseUuidSchema.safeParse(uuid);
    const parsed = confirmRecurringExpenseSchema.safeParse(data);
    if (!parsedUuid.success || !parsed.success) {
      const issues = [
        ...(parsedUuid.error?.issues ?? []),
        ...(parsed.error?.issues ?? []),
      ];
      return new ActionError(
        ErrorCode.INVALID_INPUT,
        issues[0]?.message
      ).toFailureResult();
    }

    await confirmRecurringExpense(familyUuid, parsedUuid.data, parsed.data);

    // 지출이 새로 생기므로 거래를 보이는 화면을 모두 다시 읽는다
    revalidateTransactionPaths();

    return successResult(undefined);
  } catch (error) {
    return toConfirmFailure(error);
  }
}

/**
 * 확인 대기가 이미 사라진 실패는 코드를 살려 화면이 목록을 새로 읽게 한다.
 * 공통 처리는 404 와 409 를 기본 문구로 바꾼다.
 */
function toConfirmFailure(error: unknown): ActionResult<never> {
  const code =
    error instanceof ServerApiError ? businessError(error.errorData)?.code : undefined;
  if (
    code === ErrorCode.RECURRING_EXPENSE_NOT_FOUND ||
    code === ErrorCode.RECURRING_EXPENSE_ALREADY_RECORDED ||
    code === ErrorCode.RECURRING_EXPENSE_NOT_CONFIRMABLE
  ) {
    return new ActionError(code).toFailureResult();
  }
  return handleActionError(error, "고정지출을 기록하지 못했습니다");
}

export async function deleteRecurringExpenseAction(
  uuid: string
): Promise<ActionResult<void>> {
  try {
    await requireAuth();

    const familyUuid = await getSelectedFamilyUuid();
    if (!familyUuid) {
      throw ActionError.familyNotSelected();
    }

    if (!uuid) {
      throw ActionError.invalidInput("uuid", uuid, "필수 값입니다");
    }

    await deleteRecurringExpense(familyUuid, uuid);

    revalidatePath("/transactions");
    revalidatePath("/analytics");

    return successResult(undefined);
  } catch (error) {
    return handleActionError(error, "고정지출 삭제에 실패했습니다");
  }
}

export async function getRecurringExpensesAction(
  month?: string
): Promise<ActionResult<GetRecurringExpensesResponse>> {
  try {
    await requireAuth();

    const familyUuid = await getSelectedFamilyUuid();
    if (!familyUuid) {
      throw ActionError.familyNotSelected();
    }

    const result = await getRecurringExpenses(familyUuid, month);

    return successResult(result);
  } catch (error) {
    return handleActionError(error, "고정지출 조회에 실패했습니다");
  }
}

export async function getRecurringExpensesTotalAction(): Promise<
  ActionResult<number>
> {
  try {
    await requireAuth();

    const familyUuid = await getSelectedFamilyUuid();
    if (!familyUuid) {
      throw ActionError.familyNotSelected();
    }

    const result = await getRecurringExpensesMonthlyTotal(familyUuid);

    return successResult(result);
  } catch (error) {
    return handleActionError(error, "고정지출 합계 조회에 실패했습니다");
  }
}
