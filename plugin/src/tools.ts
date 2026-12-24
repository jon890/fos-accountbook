import { toolDescription } from "./tool-metadata.ts";
import { z } from "zod";
import {
  AccountbookClient,
  AccountbookError,
  confirmRecurringExpenseOptions,
  expensePageSchema,
  expenseSchema,
  expenseWriteOptions,
  responseData,
  transactionSchema,
  transactionPageSchema,
  safeError,
  configuredValue,
} from "./client.ts";
import {
  cardInputMessage,
  cardTransactionToolDefinitions,
  previewCardTransactions,
  submitCardTransactions,
} from "./card-transactions.ts";
import {
  ScreenshotImportError,
  screenshotImport,
  screenshotToolDefinitions,
} from "./screenshot-tools.ts";

import {
  addPaymentMethod,
  listPaymentMethods,
  paymentMethodKey,
  paymentMethodNameSchema,
} from "./payment-methods.ts";
import { writeOutputFile } from "./output-file.ts";
import {
  getBriefingLines,
  getBudgetTotalAsOf,
  getGoalProgress,
  getMonthlyGoals,
  GoalChangedError,
  monthlyGoalToolDefinitions,
  updateMonthlyGoals,
} from "./monthly-goals.ts";

const uuid = z.string().uuid();
const day = z.iso.date();
const date = z
  .string()
  .regex(/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,3})?$/)
  .refine((value) => {
    const parsedDay = day.safeParse(value.slice(0, 10));
    return (
      parsedDay.success &&
      Number(value.slice(11, 13)) < 24 &&
      Number(value.slice(14, 16)) < 60 &&
      Number(value.slice(17, 19)) < 60
    );
  });
const amount = z
  .number()
  .positive()
  .max(9_999_999_999.99)
  .refine((value) => Math.abs(value * 100 - Math.round(value * 100)) < 0.0001);
const month = z.string().regex(/^\d{4}-(0[1-9]|1[0-2])$/);
const scheduleDay = z.number().int().min(1).max(31);
const payMonths = z.array(z.number().int().min(1).max(12)).min(1).max(12);
const recordMode = z.enum(["AUTO", "CONFIRM"]);
const incomeScheduleInput = z.discriminatedUnion("kind", [
  z.strictObject({ kind: z.literal("DAY_OF_MONTH"), dayOfMonth: scheduleDay }),
  z.strictObject({ kind: z.literal("LAST_DAY") }),
]);
const recurringFields = ["name", "amount", "dayOfMonth", "lastDay", "payMonths", "recordMode"];
const familyShape = { familyUuid: uuid.optional() };
const recordShape = { ...familyShape, transactionUuid: uuid };
const fields = {
  categoryUuid: uuid.optional(),
  categoryName: z.string().trim().min(1).max(50).optional(),
  amount: amount.optional(),
  description: z.string().max(1000).optional(),
  date: date.optional(),
};
// 지출에만 있는 칸이다. 결제 금액과 오늘 날짜로 정해지는 상한은 가계부 서버가 검사한다.
const expenseFields = {
  excludeFromBudget: z.boolean().optional(),
  refundAmount: z.number().int().min(0).max(9_999_999_999).optional(),
  refundedOn: day.optional(),
  paymentMethodName: paymentMethodNameSchema.optional(),
};

export const toolDefinitions = {
  list_families: {
    description: toolDescription("list_families"),
    schema: z.strictObject({}),
  },
  list_categories: {
    description: toolDescription("list_categories"),
    schema: z.strictObject(familyShape),
  },
  list_payment_methods: {
    description: toolDescription("list_payment_methods"),
    schema: z.strictObject(familyShape),
  },
  list_expenses: { description: toolDescription("list_expenses"), schema: listSchema(true) },
  list_incomes: { description: toolDescription("list_incomes"), schema: listSchema(false) },
  get_expense: {
    description: toolDescription("get_expense"),
    schema: z.strictObject(recordShape),
  },
  get_income: {
    description: toolDescription("get_income"),
    schema: z.strictObject(recordShape),
  },
  create_expense: {
    description: toolDescription("create_expense"),
    schema: createSchema(true),
  },
  create_income: { description: toolDescription("create_income"), schema: createSchema(false) },
  update_expense: {
    description: toolDescription("update_expense"),
    schema: updateSchema(true),
  },
  update_income: {
    description: toolDescription("update_income"),
    schema: updateSchema(false),
  },
  delete_expense: {
    description: toolDescription("delete_expense"),
    schema: deleteSchema(true),
  },
  delete_income: {
    description: toolDescription("delete_income"),
    schema: deleteSchema(false),
  },
  list_recurring_expenses: {
    description: toolDescription("list_recurring_expenses"),
    schema: z.strictObject({ ...familyShape, month: month.optional() }),
  },
  update_recurring_expense: {
    description: toolDescription("update_recurring_expense"),
    schema: z
      .strictObject({
        ...familyShape,
        recurringExpenseUuid: uuid,
        name: z.string().trim().min(1).max(100).optional(),
        amount: amount.optional(),
        dayOfMonth: scheduleDay.optional(),
        lastDay: z.boolean().optional(),
        payMonths: payMonths.refine((v) => new Set(v).size === v.length).optional(),
        recordMode: recordMode.optional(),
        categoryUuid: fields.categoryUuid,
        categoryName: fields.categoryName,
        confirmed: z.literal(true),
      })
      .refine((v) => !(v.lastDay && v.dayOfMonth !== undefined))
      .refine((v) =>
        [...recurringFields, "categoryUuid", "categoryName"].some(
          (key) => v[key as keyof typeof v] !== undefined,
        ),
      ),
  },
  confirm_recurring_expense: {
    description: toolDescription("confirm_recurring_expense"),
    schema: z.strictObject({
      ...familyShape,
      recurringExpenseUuid: uuid,
      yearMonth: month,
      amount,
      date: day.optional(),
      confirmed: z.literal(true),
    }),
  },
  list_recurring_incomes: {
    description: toolDescription("list_recurring_incomes"),
    schema: z.strictObject({ ...familyShape, month: month.optional() }),
  },
  update_recurring_income: {
    description: toolDescription("update_recurring_income"),
    schema: z
      .strictObject({
        ...familyShape,
        recurringIncomeUuid: uuid,
        name: z.string().trim().min(1).max(100).optional(),
        amount: amount.optional(),
        schedule: incomeScheduleInput.optional(),
        categoryUuid: fields.categoryUuid,
        categoryName: fields.categoryName,
        confirmed: z.literal(true),
      })
      .refine(({ name, amount, schedule, categoryUuid, categoryName }) =>
        [name, amount, schedule, categoryUuid, categoryName].some((value) => value !== undefined),
      ),
  },
  get_budget_summary: {
    description: toolDescription("get_budget_summary"),
    schema: z.strictObject({ ...familyShape, month }),
  },
  ...screenshotToolDefinitions,
  ...cardTransactionToolDefinitions,
  ...monthlyGoalToolDefinitions,
};

// 서버의 BigDecimal 금액은 숫자나 숫자 문자열로 온다. 0 은 「한도 없음」 같은 뜻을 가지므로 그대로 둔다.
const budgetAmount = z
  .union([z.number(), z.string().regex(/^\d+(?:\.\d+)?$/)])
  .transform(Number)
  .pipe(z.number().finite().min(0));
const budgetLineSchema = z.object({ spent: budgetAmount, limit: budgetAmount });
const budgetSummarySchema = z.object({
  total: budgetLineSchema,
  living: budgetLineSchema,
  allocationExceeded: z.boolean(),
  items: z.array(
    z.object({ budgetItemUuid: uuid, name: z.string(), limit: budgetAmount, spent: budgetAmount }),
  ),
});
// 한도를 정하지 않았으면 남은 돈이 없다(null). 항목과 월 예산은 한도 0 이 「정하지 않음」 이다.
// 소수 금액의 부동소수점 오차는 둘째 자리에서 없앤다.
const withRemaining = <T extends z.infer<typeof budgetLineSchema>>(
  line: T,
  limited = line.limit > 0,
) => ({
  ...line,
  remaining: limited ? Math.round((line.limit - line.spent) * 100) / 100 : null,
});
const budgetItemsSchema = z.array(z.object({ uuid, categoryUuids: z.array(uuid) }));

const recurringAmount = z
  .union([z.number().finite(), z.string().regex(/^\d+(?:\.\d{1,2})?$/)])
  .refine((value) => Number(value) > 0);
// 일정 칸이 없던 백엔드로 되돌려도 목록을 읽도록 없는 칸은 null(모름)로 채운다.
// 그 백엔드는 매달 자동 기록이 아닌 설정의 납부일을 0 으로 준다.
const recurringItemSchema = z
  .object({
    uuid,
    name: z.string(),
    amount: recurringAmount,
    dayOfMonth: z.number().int().min(0).max(31),
    lastDay: z.boolean().nullable().default(null),
    payMonths: payMonths.nullable().default(null),
    recordMode: recordMode.nullable().default(null),
    dueDate: day.nullable().default(null),
    monthStatus: z
      .enum(["NOT_DUE", "RECORDED", "NOT_APPLIED", "PENDING", "SCHEDULED", "MISSED"])
      .nullable()
      .default(null),
    categoryUuid: z.string().min(1).nullable(),
    generatedThisMonth: z.boolean(),
  })
  .passthrough();
const pendingConfirmationSchema = z.object({
  recurringExpenseUuid: uuid,
  name: z.string(),
  amount: recurringAmount,
  categoryUuid: z.string().min(1).nullable(),
  yearMonth: month,
  dueDate: day,
});

const recurringIncomeItemSchema = z
  .object({
    uuid,
    name: z.string(),
    amount: recurringAmount,
    schedule: z.discriminatedUnion("kind", [
      z.object({ kind: z.literal("DAY_OF_MONTH"), dayOfMonth: scheduleDay }),
      z.object({ kind: z.literal("LAST_DAY"), dayOfMonth: z.null() }),
    ]),
    categoryUuid: uuid,
    category: z.object({ name: z.string() }).nullable(),
    processedForMonth: z.boolean(),
  })
  .transform(({ category, ...item }) => ({ ...item, categoryName: category?.name ?? null }));

function listSchema(expense: boolean) {
  return z
    .strictObject({
      ...familyShape,
      ...(expense ? { paymentMethodName: expenseFields.paymentMethodName } : {}),
      output: z.enum(["inline", "file"]).default("inline"),
      startDate: day.optional(),
      endDate: day.optional(),
      limit: z.number().int().min(1).max(100).default(20),
      page: z.number().int().min(0).default(0),
    })
    .refine((v) => !v.startDate || !v.endDate || v.startDate <= v.endDate)
    .refine((v) => v.output !== "file" || Boolean(v.startDate && v.endDate));
}

function createSchema(expense: boolean) {
  return z
    .strictObject({
      ...familyShape,
      ...fields,
      amount,
      date,
      ...(expense ? expenseFields : {}),
    })
    .refine((v) => Boolean(v.categoryUuid || v.categoryName));
}

function updateSchema(expense: boolean) {
  return z
    .strictObject({
      ...recordShape,
      ...fields,
      confirmed: z.literal(true),
      ...(expense ? { ...expenseFields, clearPaymentMethod: z.literal(true).optional() } : {}),
    })
    .refine((v) => !("paymentMethodName" in v && "clearPaymentMethod" in v))
    .refine((v) =>
      Object.keys(v).some((key) => !["familyUuid", "transactionUuid", "confirmed"].includes(key)),
    );
}

// UUID만 보고 삭제하지 않도록 재조회한 대상의 내용을 함께 받는다.
// 표시용 필드는 DELETE 요청 본문으로 전달하지 않는다.
function deleteSchema(expense: boolean) {
  return z.strictObject({
    ...recordShape,
    confirmed: z.literal(true),
    date,
    amount,
    description: z.string().max(1000).nullable(),
    categoryName: z.string().trim().min(1).max(50).nullable(),
    ...(expense ? { recurringExpenseUuid: uuid.nullable() } : {}),
  });
}

// A 2xx answer to a change request means it was applied; an unreadable body only hides the result.
function written<T>(response: unknown, schema: z.ZodType<T>): T {
  try {
    return responseData(response, schema);
  } catch {
    throw new AccountbookError("ACCOUNTBOOK_OUTCOME_UNKNOWN");
  }
}

// UUID 와 이름이 각자 하나씩 찾아지는데 서로 다를 때만 불일치다. 종류가 다르거나 없는 값은 목록 안내로 충분하다.
function conflict(categories: NamedItem[], args: Record<string, unknown>) {
  if (!args.categoryUuid || !args.categoryName) return false;
  const byUuid = categories.filter((item) => item.uuid === args.categoryUuid);
  const byName = categories.filter((item) => item.name === args.categoryName);
  return byUuid.length === 1 && byName.length === 1 && byUuid[0].uuid !== byName[0].uuid;
}

type NamedItem = { uuid: string; name: string };
class SelectionError extends Error {
  constructor(
    public readonly code: string,
    message: string,
  ) {
    super(message);
  }
}

export class AccountbookTools {
  constructor(
    private readonly client: AccountbookClient,
    private readonly defaultFamilyUuid?: string,
    private readonly now: () => Date = () => new Date(),
    private readonly outputDirectory?: string,
  ) {
    // 주소와 토큰처럼 잘못된 기본 가족 설정도 서버 시작이 아니라 도구 호출에서 알린다.
    this.familyConfigValid = !defaultFamilyUuid || uuid.safeParse(defaultFamilyUuid).success;
  }
  private readonly familyConfigValid: boolean;

  async call(name: string, raw: unknown) {
    // 지출을 보내기 전에 결제수단을 만들므로, 지출이 실패해도 만든 사실은 알린다.
    let paymentMethodCreated = false;
    try {
      if (!Object.hasOwn(toolDefinitions, name))
        throw new SelectionError("ACCOUNTBOOK_UNKNOWN_TOOL", "지원하지 않는 도구입니다.");
      const definition = toolDefinitions[name as keyof typeof toolDefinitions];
      const parsed = definition.schema.safeParse(raw);
      if (!parsed.success)
        throw new SelectionError(
          "ACCOUNTBOOK_INVALID_INPUT",
          Object.hasOwn(cardTransactionToolDefinitions, name)
            ? cardInputMessage(parsed.error)
            : "요청 필드와 날짜, 금액, 확인 여부를 확인해 주세요.",
        );
      const args = parsed.data as Record<string, unknown>;
      if (!this.familyConfigValid)
        throw new SelectionError("ACCOUNTBOOK_CONFIG", "기본 가족 UUID 설정을 확인해 주세요.");
      if (name === "list_families") {
        const families = await this.families();
        if (
          this.defaultFamilyUuid &&
          !families.some((item) => item.uuid === this.defaultFamilyUuid)
        )
          throw new SelectionError("ACCOUNTBOOK_FORBIDDEN", "설정된 가족에 접근할 수 없습니다.");
        const result = {
          families,
          defaultFamilyUuid:
            this.defaultFamilyUuid ?? (families.length === 1 ? families[0].uuid : null),
        };
        return { ...this.success(result), structuredContent: result };
      }
      if (args.output === "file" && !configuredValue(this.outputDirectory))
        throw new AccountbookError("ACCOUNTBOOK_OUTPUT_UNAVAILABLE");
      if (name === "get_briefing_lines") {
        let familyUuid: string;
        try {
          familyUuid = await this.family();
        } catch (error) {
          if (error instanceof SelectionError &&
              ["ACCOUNTBOOK_FAMILY_SELECTION", "ACCOUNTBOOK_NO_FAMILY"].includes(error.code))
            return this.success({ lines: [] });
          throw error;
        }
        return this.success(await getBriefingLines(this.client, `/families/${familyUuid}`, this.now()));
      }
      const familyUuid = await this.family(args.familyUuid as string | undefined);
      const root = `/families/${familyUuid}`;
      if (name === "list_categories") return this.success(await this.categories(root));
      if (name === "list_payment_methods")
        return this.success(await listPaymentMethods(this.client, root));
      if (name === "get_monthly_goals")
        return this.success(await getMonthlyGoals(this.client, root, String(args.month)));
      if (name === "get_goal_progress")
        return this.success(await getGoalProgress(this.client, root, String(args.month)));
      if (name === "get_budget_total_as_of")
        return this.success(await getBudgetTotalAsOf(this.client, root, args));
      if (name === "update_monthly_goals")
        return this.success(await updateMonthlyGoals(
          this.client, root, args as Parameters<typeof updateMonthlyGoals>[2], this.now(), () => this.categories(root),
        ));
      // 접미사 분기로 내려가면 수입 목록 경로로 떨어지므로 이름으로 먼저 고른다.
      if (name === "get_budget_summary")
        return this.success(await this.budgetSummary(root, String(args.month)));
      if (name === "preview_card_transactions")
        return this.success(await previewCardTransactions(
          this.client, root, args as Parameters<typeof previewCardTransactions>[2], () => this.categories(root),
        ));
      if (name === "submit_card_transactions")
        return this.success(await submitCardTransactions(
          this.client, root, args as Parameters<typeof submitCardTransactions>[2], () => this.categories(root),
        ));
      if (name.endsWith("_screenshot_import"))
        return this.success(
          await screenshotImport(
            this.client,
            familyUuid,
            await this.categories(root),
            args as Parameters<typeof screenshotImport>[3],
            this.now(),
          ),
        );
      if (name.endsWith("_recurring_expenses") || name.endsWith("_recurring_expense"))
        return this.success(await this.recurring(root, name, args));
      if (name === "list_recurring_incomes" || name === "update_recurring_income")
        return this.success(await this.recurringIncome(root, name, args));
      const expense = name.endsWith("expense") || name.endsWith("expenses");
      const collection = `${root}/${expense ? "expenses" : "incomes"}`;
      if (name.startsWith("list_")) {
        const filter: Record<string, string> = args.paymentMethodName
          ? { paymentMethodId: await this.paymentMethod(root, String(args.paymentMethodName)) }
          : {};
        if (args.output === "file")
          return this.success(await this.exportList(root, collection, args, expense, filter));
        const params = new URLSearchParams({
          size: String(args.limit),
          page: String(args.page),
          ...filter,
        });
        for (const key of ["startDate", "endDate"])
          if (args[key]) params.set(key, String(args[key]));
        return this.success(
          responseData(
            await this.client.request(`${collection}?${params}`),
            expense ? expensePageSchema : transactionPageSchema,
          ),
        );
      }
      const target = args.transactionUuid ? `${collection}/${args.transactionUuid}` : collection;
      if (name.startsWith("get_"))
        return this.success(
          responseData(
            await this.client.request(target),
            expense ? expenseSchema : transactionSchema,
          ),
        );
      if (name.startsWith("delete_")) {
        await this.confirmDeletion(root, target, args, expense);
        const response = await this.client.request(target, "DELETE");
        if (response !== undefined) written(response, z.null().optional());
        return this.success({ deleted: true, familyUuid, transactionUuid: args.transactionUuid });
      }
      const body = { ...args };
      for (const key of ["familyUuid", "transactionUuid", "confirmed", "categoryName", "paymentMethodName"])
        delete body[key];
      if (args.categoryName || args.categoryUuid)
        body.categoryUuid = await this.category(root, expense ? "EXPENSE" : "INCOME", args);
      // 카테고리를 고르지 못하면 결제수단도 만들지 않도록 마지막에 추가한다.
      if (args.paymentMethodName) {
        const added = await addPaymentMethod(this.client, root, String(args.paymentMethodName));
        body.paymentMethodUuid = added.uuid;
        paymentMethodCreated = added.created;
      }
      const record = written(
        await this.client.request(
          target,
          name.startsWith("create_") ? "POST" : "PUT",
          body,
          expense ? expenseWriteOptions : undefined,
        ),
        expense ? expenseSchema : transactionSchema,
      );
      return this.success(paymentMethodCreated ? { ...record, paymentMethodCreated } : record);
    } catch (error) {
      const details =
        error instanceof SelectionError || error instanceof ScreenshotImportError
          ? { code: error.code, message: error.message }
          : safeError(error);
      const extra = error instanceof ScreenshotImportError ? error.details
        : error instanceof GoalChangedError && error.current ? { details: { current: error.current } }
        : paymentMethodCreated ? { paymentMethodCreated }
        : {};
      return {
        isError: true,
        content: [{ type: "text" as const, text: JSON.stringify({ error: details, ...extra }) }],
      };
    }
  }

  private async confirmDeletion(
    root: string,
    target: string,
    args: Record<string, unknown>,
    expense: boolean,
  ) {
    const current = responseData(
      await this.client.request(target),
      transactionSchema.extend({
        amount: transactionSchema.shape.amount.transform(Number).pipe(amount),
        categoryUuid: uuid.nullable(),
        ...(expense ? { recurringExpenseUuid: uuid.nullable() } : {}),
      }),
    );
    // 상세 API는 카테고리 이름을 생략하므로 같은 가족의 현재 목록에서 해석한다.
    const category = current.categoryUuid
      ? (await this.categories(root)).find((item) => item.uuid === current.categoryUuid)
      : null;
    if (current.categoryUuid && !category)
      throw new AccountbookError("ACCOUNTBOOK_INVALID_RESPONSE");
    if (
      current.uuid !== args.transactionUuid ||
      current.date !== args.date ||
      current.amount !== args.amount ||
      current.description !== args.description ||
      (category?.name ?? null) !== args.categoryName ||
      (expense && current.recurringExpenseUuid !== args.recurringExpenseUuid)
    )
      throw new SelectionError(
        "ACCOUNTBOOK_DELETE_CONFIRMATION_MISMATCH",
        "현재 기록이 확인한 삭제 대상과 다릅니다. 다시 조회해 확인받아 주세요.",
      );
  }

  private async category(
    root: string,
    categoryType: "EXPENSE" | "INCOME",
    args: Record<string, unknown>,
    loaded?: Awaited<ReturnType<AccountbookTools["categories"]>>,
  ) {
    const categories = (loaded ?? (await this.categories(root))).filter(
      (item) => item.type === categoryType,
    );
    // 모델은 조회한 카테고리의 UUID 와 이름을 함께 보내곤 한다. 둘이 같은 카테고리를 가리킬 때만 받는다.
    const matched = categories.filter(
      (item) =>
        (!args.categoryUuid || item.uuid === args.categoryUuid) &&
        (!args.categoryName || item.name === args.categoryName),
    );
    if (matched.length !== 1)
      throw new SelectionError(
        "ACCOUNTBOOK_CATEGORY_SELECTION",
        `${conflict(categories, args) ? "categoryUuid 와 categoryName 이 서로 다른 카테고리를 가리킵니다. 하나만 보내 주세요. " : ""}${categoryType} 카테고리 목록에서 하나를 골라 주세요. 선택 가능한 이름: ${categories.map((item) => item.name).join(", ") || "없음"}`,
      );
    return matched[0].uuid;
  }

  // 조회는 결제수단을 만들지 않는다. 삭제한 결제수단은 목록에 없어 고를 수 없다.
  private async paymentMethod(root: string, name: string) {
    const items = await listPaymentMethods(this.client, root);
    const matched = items.find((item) => paymentMethodKey(item.name) === paymentMethodKey(name));
    if (!matched)
      throw new SelectionError(
        "ACCOUNTBOOK_PAYMENT_METHOD_NOT_FOUND",
        `결제수단 목록에 없는 이름입니다. 선택 가능한 이름: ${items.map((item) => item.name).join(", ") || "없음"}`,
      );
    return matched.uuid;
  }

  // 반복지출 설정은 지출 기록과 다른 자원이다. 사용자 식별자는 이름과 이어지지 않아 내보내지 않는다.
  private async recurring(root: string, name: string, args: Record<string, unknown>) {
    const collection = `${root}/recurring-expenses`;
    if (name === "confirm_recurring_expense")
      return written(
        await this.client.request(
          `${collection}/${args.recurringExpenseUuid}/confirm`,
          "POST",
          { yearMonth: args.yearMonth, amount: args.amount, date: args.date },
          confirmRecurringExpenseOptions,
        ),
        expenseSchema,
      );
    const categories = await this.categories(root);
    const names = new Map(categories.map((item) => [item.uuid, item.name]));
    const categoryName = (uuid: string | null) => (uuid ? (names.get(uuid) ?? null) : null);
    const view = (item: z.infer<typeof recurringItemSchema>) => ({
      uuid: item.uuid,
      name: item.name,
      amount: item.amount,
      dayOfMonth: item.dayOfMonth,
      lastDay: item.lastDay,
      payMonths: item.payMonths,
      recordMode: item.recordMode,
      dueDate: item.dueDate,
      monthStatus: item.monthStatus,
      categoryUuid: item.categoryUuid,
      categoryName: categoryName(item.categoryUuid),
      generatedThisMonth: item.generatedThisMonth,
    });
    if (name === "list_recurring_expenses") {
      const query = args.month ? `?${new URLSearchParams({ month: String(args.month) })}` : "";
      const data = responseData(
        await this.client.request(`${collection}${query}`),
        z.object({
          items: z.array(recurringItemSchema),
          pendingConfirmations: z.array(pendingConfirmationSchema).default([]),
        }),
      );
      return {
        month: args.month ?? null,
        items: data.items.map(view),
        pendingConfirmations: data.pendingConfirmations.map((item) => ({
          ...item,
          categoryName: categoryName(item.categoryUuid),
        })),
      };
    }
    const body: Record<string, unknown> = {};
    for (const key of recurringFields)
      if (args[key] !== undefined) body[key] = args[key];
    if (args.categoryName || args.categoryUuid)
      body.categoryUuid = await this.category(root, "EXPENSE", args, categories);
    const updated = written(
      await this.client.request(`${collection}/${args.recurringExpenseUuid}`, "PUT", body),
      recurringItemSchema,
    );
    return view(updated);
  }

  private async recurringIncome(
    root: string,
    name: "list_recurring_incomes" | "update_recurring_income",
    args: Record<string, unknown>,
  ) {
    const collection = `${root}/recurring-incomes`;
    if (name === "list_recurring_incomes") {
      const query = args.month ? `?${new URLSearchParams({ month: String(args.month) })}` : "";
      const { items } = responseData(
        await this.client.request(`${collection}${query}`),
        z.object({ items: z.array(recurringIncomeItemSchema) }),
      );
      return { month: args.month ?? null, items };
    }
    const body: Record<string, unknown> = {};
    for (const key of ["name", "amount", "schedule"])
      if (args[key] !== undefined) body[key] = args[key];
    if (args.categoryName || args.categoryUuid)
      body.categoryUuid = await this.category(root, "INCOME", args);
    return written(
      await this.client.request(`${collection}/${args.recurringIncomeUuid}`, "PUT", body),
      recurringIncomeItemSchema,
    );
  }

  // 서버가 계산한 값을 그대로 넘기고 남은 돈만 더한다. 한도를 넘었는지는 호출하는 스킬이 판정한다.
  private async budgetSummary(root: string, month: string) {
    const params = new URLSearchParams({
      year: month.slice(0, 4),
      month: String(Number(month.slice(5, 7))),
    });
    const summary = responseData(
      await this.client.request(`${root}/dashboard/budget-summary?${params}`),
      budgetSummarySchema,
    );
    const budgetItems = responseData(
      await this.client.request(`${root}/budget-items`),
      budgetItemsSchema,
    );
    const names = new Map((await this.categories(root)).map((item) => [item.uuid, item.name]));
    const categoryUuids = new Map(budgetItems.map((item) => [item.uuid, item.categoryUuids]));
    const items = summary.items.map((item) => {
      const members = categoryUuids.get(item.budgetItemUuid);
      // 두 요청 사이에 예산 항목이 바뀌면 카테고리를 짝지을 수 없다.
      if (!members) throw new AccountbookError("ACCOUNTBOOK_INVALID_RESPONSE");
      return withRemaining({
        uuid: item.budgetItemUuid,
        name: item.name,
        limit: item.limit,
        spent: item.spent,
        categories: members.map((categoryUuid) => ({
          uuid: categoryUuid,
          name: names.get(categoryUuid) ?? null,
        })),
      });
    });
    return {
      month,
      total: withRemaining(summary.total),
      // 월 예산이 있으면 생활비 한도 0 은 항목 한도가 예산을 다 차지했다는 뜻이라, 쓴 만큼 넘은 것이다.
      living: withRemaining(summary.living, summary.total.limit > 0),
      allocationExceeded: summary.allocationExceeded,
      items,
    };
  }

  private success(value: unknown) {
    return { content: [{ type: "text" as const, text: JSON.stringify(value) }] };
  }
  private async exportList(
    root: string,
    collection: string,
    args: Record<string, unknown>,
    expense: boolean,
    filter: Record<string, string>,
  ) {
    const categories = await this.categories(root);
    const names = new Map(categories.map((item) => [item.uuid, item.name]));
    const budgetExcluded = new Map(categories.map((item) => [item.uuid, item.excludeFromBudget]));
    // 목록 파일(JSONL)의 칸이다. 칸의 뜻은 docs/contracts/mcp-tools.md 「목록 파일」이 갖고, 스킬의 계산 스크립트가 이 칸을 읽는다.
    const columns = [
      "uuid",
      "date",
      "amount",
      "categoryName",
      "categoryUuid",
      "userUuid",
      "description",
      ...(expense ? ["recurringExpenseUuid"] : []),
      "excludeFromBudget",
      ...(expense
        ? [
            "categoryExcludeFromBudget",
            "countsTowardBudget",
            "refundAmount",
            "refundedOn",
            "netAmount",
            "paymentMethodName",
          ]
        : []),
    ];
    const rows: Record<string, unknown>[] = [];
    const seen = new Set<string>();
    let expectedCount: number | undefined;
    let expectedPages: number | undefined;
    const wholeWon = z
      .union([z.number(), z.string().regex(/^\d+(?:\.0{1,2})?$/)])
      .transform(Number)
      .pipe(z.number().int().min(0).max(Number.MAX_SAFE_INTEGER));
    const itemSchema = transactionSchema.extend({
      amount: wholeWon.pipe(z.number().positive()),
      categoryUuid: z.string().min(1).nullable(),
      userUuid: z.string().min(1),
      ...(expense
        ? {
            excludeFromBudget: z.boolean(),
            recurringExpenseUuid: z.string().min(1).nullable(),
            refundAmount: wholeWon,
            refundedOn: day.nullable(),
            // 전액 환급받은 지출의 실부담액은 0 이다.
            netAmount: wholeWon,
            paymentMethodName: z.string().nullable(),
          }
        : { excludeFromBudget: z.boolean().default(false) }),
    });
    for (let page = 0; page < 100; page++) {
      const params = new URLSearchParams({
        size: "100",
        page: String(page),
        startDate: String(args.startDate),
        endDate: String(args.endDate),
        ...filter,
      });
      const data = responseData(
        await this.client.request(`${collection}?${params}`),
        expense ? expensePageSchema : transactionPageSchema,
      );
      if (data.totalPages > 100 || data.totalElements > 10_000)
        throw new SelectionError(
          "ACCOUNTBOOK_OUTPUT_LIMIT",
          "조회 범위가 10,000건 또는 100페이지를 넘습니다. 기간을 줄여 다시 요청해 주세요.",
        );
      expectedCount ??= data.totalElements;
      expectedPages ??= data.totalPages;
      if (
        data.currentPage !== page ||
        data.totalElements !== expectedCount ||
        data.totalPages !== expectedPages ||
        data.items.length > 100 ||
        (data.totalPages === 0 && data.items.length > 0)
      )
        throw new AccountbookError("ACCOUNTBOOK_INVALID_RESPONSE");
      for (const raw of data.items) {
        const parsed = itemSchema.safeParse(raw);
        if (!parsed.success) throw new AccountbookError("ACCOUNTBOOK_INVALID_RESPONSE");
        const item = parsed.data;
        if (
          seen.has(item.uuid) ||
          item.date.slice(0, 10) < String(args.startDate) ||
          item.date.slice(0, 10) > String(args.endDate)
        )
          throw new AccountbookError("ACCOUNTBOOK_INVALID_RESPONSE");
        seen.add(item.uuid);
        if (seen.size > 10_000)
          throw new SelectionError("ACCOUNTBOOK_OUTPUT_LIMIT", "기간을 줄여 다시 요청해 주세요.");
        const categoryExcludeFromBudget =
          item.categoryUuid !== null && budgetExcluded.get(item.categoryUuid) === true;
        rows.push({
          uuid: item.uuid,
          date: item.date,
          amount: item.amount,
          categoryName: item.categoryUuid ? (names.get(item.categoryUuid) ?? null) : null,
          categoryUuid: item.categoryUuid,
          userUuid: item.userUuid,
          description: item.description,
          ...(expense ? { recurringExpenseUuid: item.recurringExpenseUuid } : {}),
          excludeFromBudget: item.excludeFromBudget,
          ...(expense
            ? {
                categoryExcludeFromBudget,
                countsTowardBudget:
                  !item.excludeFromBudget &&
                  !categoryExcludeFromBudget &&
                  item.recurringExpenseUuid === null,
                refundAmount: item.refundAmount,
                refundedOn: item.refundedOn,
                netAmount: item.netAmount,
                paymentMethodName: item.paymentMethodName,
              }
            : {}),
        });
      }
      if (page + 1 >= data.totalPages) {
        if (seen.size !== expectedCount) throw new AccountbookError("ACCOUNTBOOK_INVALID_RESPONSE");
        const file = await writeOutputFile(
          configuredValue(this.outputDirectory)!,
          expense ? "list_expenses" : "list_incomes",
          rows,
          this.now(),
        );
        return { file, count: rows.length, from: args.startDate, to: args.endDate, columns };
      }
      if (data.items.length === 0) throw new AccountbookError("ACCOUNTBOOK_INVALID_RESPONSE");
    }
    throw new SelectionError("ACCOUNTBOOK_OUTPUT_LIMIT", "기간을 줄여 다시 요청해 주세요.");
  }
  private async families(): Promise<NamedItem[]> {
    const schema = z.array(z.object({ uuid, name: z.string() }));
    return responseData(await this.client.request("/families"), schema);
  }
  private async categories(root: string) {
    const schema = z.array(
      z.object({
        uuid,
        name: z.string(),
        type: z.enum(["EXPENSE", "INCOME"]),
        excludeFromBudget: z.boolean(),
      }),
    );
    return responseData(await this.client.request(`${root}/categories`), schema);
  }
  private async family(explicit?: string): Promise<string> {
    const selected = explicit ?? this.defaultFamilyUuid;
    if (selected) return selected;
    const families = await this.families();
    if (families.length === 1) return families[0].uuid;
    throw new SelectionError(
      families.length ? "ACCOUNTBOOK_FAMILY_SELECTION" : "ACCOUNTBOOK_NO_FAMILY",
      families.length
        ? "가족이 여러 개입니다. 가족 목록에서 하나를 골라 주세요."
        : "접근할 가족이 없습니다. 가계부에서 가족을 만들어 주세요.",
    );
  }
}
