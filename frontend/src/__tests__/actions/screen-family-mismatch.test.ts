/**
 * 화면의 가족이 지금 고른 가족과 다를 때 등록과 수정이 저장하지 않는지 확인한다 (ADR-F44)
 * @jest-environment node
 */

jest.mock("@/lib/env/server.env", () => ({
  serverEnv: { BACKEND_API_URL: "http://localhost:8080" },
}));
jest.mock("@/lib/server/auth/auth", () => ({
  handlers: {},
  auth: jest.fn(),
  signIn: jest.fn(),
  signOut: jest.fn(),
}));
jest.mock("@/lib/server/auth/auth-helpers");
jest.mock("@/services/expense/expense-service");
jest.mock("@/services/income/income-service");
jest.mock("@/services/category/category-service");
jest.mock("@/services/budget-item/budget-item-service");
jest.mock("@/services/installment/installment-service");
jest.mock("@/services/payment-method/payment-method-service");
jest.mock("@/services/recurring-expense/recurring-expense-service");
jest.mock("@/services/recurring-income/recurring-income-service");
jest.mock("next/cache", () => ({ revalidatePath: jest.fn() }));

import { createBudgetItemAction } from "@/actions/budget-item/create-budget-item-action";
import { updateBudgetItemAction } from "@/actions/budget-item/update-budget-item-action";
import { createCategoryAction } from "@/actions/category/create-category-action";
import { updateCategoryAction } from "@/actions/category/update-category-action";
import { createExpenseAction } from "@/actions/expense/create-expense-action";
import { updateExpenseAction } from "@/actions/expense/update-expense-action";
import { createIncomeAction } from "@/actions/income/create-income-action";
import { updateIncomeAction } from "@/actions/income/update-income-action";
import { createInstallmentAction } from "@/actions/installment/create-installment-action";
import { updateInstallmentAction } from "@/actions/installment/update-installment-action";
import { createPaymentMethodAction } from "@/actions/payment-method/create-payment-method-action";
import { updatePaymentMethodAction } from "@/actions/payment-method/update-payment-method-action";
import {
  confirmRecurringExpenseAction,
  createRecurringExpenseAction,
  updateRecurringExpenseAction,
} from "@/actions/recurring-expense";
import {
  createRecurringIncomeAction,
  updateRecurringIncomeAction,
} from "@/actions/recurring-income";
import { getSelectedFamilyUuid } from "@/lib/server/auth/auth-helpers";
import { FAMILY_CHANGED_MESSAGE } from "@/lib/server/auth/screen-family";
import * as budgetItemService from "@/services/budget-item/budget-item-service";
import * as categoryService from "@/services/category/category-service";
import * as expenseService from "@/services/expense/expense-service";
import * as incomeService from "@/services/income/income-service";
import * as installmentService from "@/services/installment/installment-service";
import * as paymentMethodService from "@/services/payment-method/payment-method-service";
import * as recurringExpenseService from "@/services/recurring-expense/recurring-expense-service";
import * as recurringIncomeService from "@/services/recurring-income/recurring-income-service";

const SCREEN_FAMILY = "family-1";
const SELECTED_FAMILY = "family-2";
const UUID = "3f2b8c1e-6d4a-4b7e-9c2f-1a5d8e7b6c40";
const initialState = { message: "", errors: {}, success: false };

function form(uuidField?: string) {
  const formData = new FormData();
  formData.append("familyUuid", SCREEN_FAMILY);
  if (uuidField) formData.append(uuidField, UUID);
  formData.append("amount", "10000");
  formData.append("categoryId", UUID);
  formData.append("date", "2026-10-10");
  return formData;
}

const category = { type: "EXPENSE" as const, name: "간식" };
const budgetItem = { name: "용돈", monthlyLimit: 10000, categoryUuids: [UUID] };
const installment = { name: "냉장고", totalAmount: 1200000, installmentMonths: 12, startMonth: "2026-10" };
const recurringExpense = { name: "구독료", categoryUuid: UUID, amount: 10000, dayOfMonth: 25, payMonths: [6], recordMode: "AUTO" };
const confirmation = { yearMonth: "2026-10", amount: 10000, date: "2026-10-10" };
const recurringIncome = {
  name: "월급",
  categoryUuid: UUID,
  amount: 10000,
  schedule: { kind: "LAST_DAY" },
};

const formActions = [
  ["지출 등록", () => createExpenseAction(initialState, form()), expenseService.createExpense],
  ["지출 수정", () => updateExpenseAction(initialState, form("expenseUuid")), expenseService.updateExpense],
  ["수입 등록", () => createIncomeAction(initialState, form()), incomeService.createIncome],
  ["수입 수정", () => updateIncomeAction(initialState, form("incomeUuid")), incomeService.updateIncome],
] as const;

const dataActions = [
  ["카테고리 등록", () => createCategoryAction(SCREEN_FAMILY, category), categoryService.createCategory],
  ["카테고리 수정", () => updateCategoryAction(UUID, { name: "간식" }, SCREEN_FAMILY), categoryService.updateCategory],
  ["예산 항목 등록", () => createBudgetItemAction(budgetItem, SCREEN_FAMILY), budgetItemService.createBudgetItem],
  ["예산 항목 수정", () => updateBudgetItemAction(UUID, budgetItem, SCREEN_FAMILY), budgetItemService.updateBudgetItem],
  ["할부 등록", () => createInstallmentAction(installment, SCREEN_FAMILY), installmentService.createInstallment],
  ["할부 수정", () => updateInstallmentAction(UUID, installment, SCREEN_FAMILY), installmentService.updateInstallment],
  ["결제수단 추가", () => createPaymentMethodAction("생활비 카드", SCREEN_FAMILY), paymentMethodService.createPaymentMethod],
  ["결제수단 이름 변경", () => updatePaymentMethodAction(UUID, "생활비 카드", SCREEN_FAMILY), paymentMethodService.updatePaymentMethod],
  ["고정 지출 등록", () => createRecurringExpenseAction(recurringExpense, SCREEN_FAMILY), recurringExpenseService.createRecurringExpense],
  ["고정 지출 수정", () => updateRecurringExpenseAction(UUID, recurringExpense, SCREEN_FAMILY), recurringExpenseService.updateRecurringExpense],
  ["고정 지출 확인", () => confirmRecurringExpenseAction(UUID, confirmation, SCREEN_FAMILY), recurringExpenseService.confirmRecurringExpense],
  ["고정 수입 등록", () => createRecurringIncomeAction(recurringIncome, SCREEN_FAMILY), recurringIncomeService.createRecurringIncome],
  ["고정 수입 수정", () => updateRecurringIncomeAction(UUID, recurringIncome, SCREEN_FAMILY), recurringIncomeService.updateRecurringIncome],
] as const;

describe("화면의 가족이 지금 고른 가족과 다를 때", () => {
  beforeEach(() => {
    jest.clearAllMocks();
    jest.mocked(getSelectedFamilyUuid).mockResolvedValue(SELECTED_FAMILY);
  });

  it.each(formActions)("%s은 저장하지 않고 알릴 문구와 코드를 돌려준다", async (_name, run, save) => {
    expect(await run()).toMatchObject({
      success: false,
      message: FAMILY_CHANGED_MESSAGE,
      errorCode: "F003",
    });
    expect(save).not.toHaveBeenCalled();
  });

  it.each(dataActions)("%s은 저장하지 않고 알릴 문구와 코드를 돌려준다", async (_name, run, save) => {
    expect(await run()).toMatchObject({
      success: false,
      error: { code: "F003", message: FAMILY_CHANGED_MESSAGE },
    });
    expect(save).not.toHaveBeenCalled();
  });

  it.each([...formActions, ...dataActions])("%s은 같은 가족이면 그 가족에 저장한다", async (_name, run, save) => {
    jest.mocked(getSelectedFamilyUuid).mockResolvedValue(SCREEN_FAMILY);
    await run();
    expect(jest.mocked(save as jest.Mock).mock.calls).toHaveLength(1);
    expect(jest.mocked(save as jest.Mock).mock.calls[0][0]).toBe(SCREEN_FAMILY);
  });
});
