import { z } from "zod";
import { AccountbookClient, AccountbookError, responseData } from "./client.ts";
import { toolDescription } from "./tool-metadata.ts";

const uuid = z.string().uuid();
const month = z.string().regex(/^\d{4}-(0[1-9]|1[0-2])$/);
const offsetTime = z.iso.datetime({ offset: true });
const withoutRegion = (value: string) => value.replace(/\[[\w./+:\-]+\]$/, "");
const atInput = z.string().refine((value) => offsetTime.safeParse(withoutRegion(value)).success);
const version = z.number().int().min(0).max(2_147_483_647);
const reason = z.string().min(1).max(200).regex(/^[^\r\n]+$/);
const categoryName = z.string().nullable();
const goalAmount = z.number().int().min(0).max(9_999_999_999_999);
const decimal = z.string().regex(/^\d+(?:\.\d{1,2})?$/);
const family = { familyUuid: uuid.optional() };
const updateInput = z.strictObject({
  familyUuid: uuid,
  month,
  expectedVersion: version,
  confirmed: z.literal(true),
  items: z.array(z.strictObject({ categoryUuid: uuid, categoryName, amount: goalAmount, reason }))
    .refine((items) => new Set(items.map((item) => item.categoryUuid.toLowerCase())).size === items.length),
});

const readMonth = z.strictObject({ ...family, month });
const readAsOf = z.strictObject({ ...family, month: month.optional(), at: atInput.optional() });

export const monthlyGoalToolDefinitions = {
  get_monthly_goals: { description: toolDescription("get_monthly_goals"), schema: readMonth },
  update_monthly_goals: { description: toolDescription("update_monthly_goals"), schema: updateInput },
  get_goal_progress: { description: toolDescription("get_goal_progress"), schema: readMonth },
  get_budget_total_as_of: { description: toolDescription("get_budget_total_as_of"), schema: readAsOf },
  get_briefing_lines: { description: toolDescription("get_briefing_lines"), schema: z.strictObject({}) },
};

const goalsSchema = z.object({
  month,
  version,
  confirmedAt: offsetTime.nullable(),
  confirmedByName: z.string().nullable(),
  confirmedByMe: z.boolean(),
  items: z.array(z.object({ categoryUuid: uuid, categoryName, amount: decimal, reason })),
});
const progressSchema = z.object({
  month,
  version,
  items: z.array(z.object({
    categoryUuid: uuid, categoryName, goal: decimal, spent: decimal, remaining: decimal, over: decimal,
    percent: z.number().int().nonnegative().nullable(), over80: z.boolean(), over100: z.boolean(),
  })),
});
const totalSchema = z.discriminatedUnion("tracked", [
  z.object({ month, at: offsetTime, tracked: z.literal(true), total: decimal }),
  z.object({ month, at: offsetTime, tracked: z.literal(false), total: z.null() }),
]);

const moneyFields = new Set(["amount", "goal", "spent", "remaining", "over", "total"]);
const decimalResponse = {
  // BigDecimal 이 JSON 숫자로 와도 자바스크립트 숫자로 반올림되기 전 표기를 쓴다.
  parse: (text: string) => JSON.parse(text, (key, value: unknown, context?: { source: string }) =>
    typeof value === "number" && moneyFields.has(key) ? context?.source : value,
  ),
};

export class GoalChangedError extends AccountbookError {
  constructor(public readonly current?: z.infer<typeof goalsSchema>) {
    super("ACCOUNTBOOK_GOAL_CHANGED", 409);
  }
}

function goalError(status: number, body: unknown, targetMonth: string) {
  const error = z.object({ code: z.string(), data: goalsSchema.optional().catch(undefined) }).safeParse(body);
  if (!error.success) return;
  const { code, data } = error.data;
  if (status === 409 && code === "MG001")
    return new GoalChangedError(data?.month === targetMonth ? data : undefined);
  if (status === 400 && code === "MG002")
    return new AccountbookError("ACCOUNTBOOK_GOAL_MONTH_NOT_EDITABLE", status);
  if (status === 400 && code === "MG003")
    return new AccountbookError("ACCOUNTBOOK_GOAL_CATEGORY_EXCLUDED", status);
}

function goalPath(root: string, targetMonth: string) {
  return `${root}/monthly-goals/${targetMonth}`;
}

function inMonth<T extends { month: string }>(data: T, requested?: string): T {
  if (requested !== undefined && requested !== data.month)
    throw new AccountbookError("ACCOUNTBOOK_INVALID_RESPONSE");
  return data;
}

export async function getMonthlyGoals(client: AccountbookClient, root: string, targetMonth: string) {
  const response = await client.request(goalPath(root, targetMonth), "GET", undefined, decimalResponse);
  return inMonth(responseData(response, goalsSchema), targetMonth);
}

export async function getGoalProgress(client: AccountbookClient, root: string, targetMonth: string) {
  const response = await client.request(`${goalPath(root, targetMonth)}/progress`, "GET", undefined, decimalResponse);
  return inMonth(responseData(response, progressSchema), targetMonth);
}

export async function getBudgetTotalAsOf(client: AccountbookClient, root: string, args: z.infer<typeof readAsOf>) {
  const params = new URLSearchParams();
  if (args.month) params.set("month", args.month);
  if (args.at) params.set("at", withoutRegion(args.at));
  const query = params.size ? `?${params}` : "";
  const response = await client.request(`${root}/dashboard/budget-total-as-of${query}`, "GET", undefined, decimalResponse);
  return inMonth(responseData(response, totalSchema), args.month);
}

const seoulDate = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Seoul" });

function nextMonth(value: string): string {
  const [year, number] = value.split("-").map(Number);
  return number === 12 ? `${year + 1}-01` : `${year}-${String(number + 1).padStart(2, "0")}`;
}

type Category = { uuid: string; name: string; type: string; excludeFromBudget: boolean };

export async function updateMonthlyGoals(
  client: AccountbookClient,
  root: string,
  args: z.infer<typeof updateInput>,
  now: Date,
  loadCategories: () => Promise<Category[]>,
) {
  const currentMonth = seoulDate.format(now).slice(0, 7);
  if (args.month !== currentMonth && args.month !== nextMonth(currentMonth))
    throw new AccountbookError("ACCOUNTBOOK_GOAL_MONTH_NOT_EDITABLE");

  const current = await getMonthlyGoals(client, root, args.month);
  if (current.version !== args.expectedVersion) throw new GoalChangedError(current);

  if (args.items.length) {
    const categories = new Map((await loadCategories()).map((item) => [item.uuid, item]));
    const previous = new Map(current.items.map((item) => [item.categoryUuid, item]));
    for (const item of args.items) {
      const category = categories.get(item.categoryUuid);
      const existing = previous.get(item.categoryUuid);
      const unchanged = existing && existing.amount.replace(/\.0+$/, "") === String(item.amount)
        && existing.reason === item.reason;
      if ((!category && !unchanged) || category?.type === "INCOME" || (category?.name ?? null) !== item.categoryName)
        throw new AccountbookError("ACCOUNTBOOK_GOAL_CATEGORY_CHANGED");
      if (category?.excludeFromBudget && !unchanged)
        throw new AccountbookError("ACCOUNTBOOK_GOAL_CATEGORY_EXCLUDED");
    }
  }
  const response = await client.request(goalPath(root, args.month), "PUT", {
    expectedVersion: args.expectedVersion,
    items: args.items.map(({ categoryUuid, amount, reason }) => ({ categoryUuid, amount, reason })),
  }, { ...decimalResponse, errorFrom: (status, body) => goalError(status, body, args.month) });
  try {
    return inMonth(responseData(response, goalsSchema), args.month);
  } catch {
    throw new AccountbookError("ACCOUNTBOOK_OUTCOME_UNKNOWN");
  }
}

function formatWon(amount: string): string {
  const [whole, fraction] = amount.split(".");
  const grouped = whole.replace(/\B(?=(\d{3})+(?!\d))/g, ",");
  return fraction && /[1-9]/.test(fraction) ? `${grouped}.${fraction}원` : `${grouped}원`;
}

export async function getBriefingLines(client: AccountbookClient, root: string, now: Date) {
  const progress = await getGoalProgress(client, root, seoulDate.format(now).slice(0, 7));
  const items = progress.items
    .flatMap((item) => item.over80 && item.categoryName !== null
      ? [{ ...item, name: item.categoryName.replace(/[\r\n\u000b\u000c\u0085\u2028\u2029]+/g, " ") }]
      : [])
    .sort((a, b) =>
      Number(b.percent === null) - Number(a.percent === null) ||
      (b.percent ?? 0) - (a.percent ?? 0) ||
      a.name.localeCompare(b.name, "ko"),
    );
  const parts = items.map(({ name, percent, remaining, over, over100 }) => {
    if (percent === null) return `${name} 목표 0원, ${formatWon(over)} 넘음`;
    const difference = over100 ? `${formatWon(over)} 넘음` : `${formatWon(remaining)} 남음`;
    return `${name} 목표의 ${percent}%, ${difference}`;
  });
  return { lines: parts.length ? [fitBriefingLine(parts)] : [] };
}

// fos-assistant 는 한 플러그인의 줄 글자(코드 포인트) 합이 이 값을 넘으면 그 플러그인의 줄을 모두 버린다.
export const BRIEFING_MAX_CHARS = 2_000;
const SEPARATOR = " · ";
const codePoints = (text: string) => [...text].length;

/** 상한을 넘으면 앞선 항목을 남기고 뒤쪽은 개수만 알린다. 줄 전체가 버려지지 않게 하려는 것이다. */
function fitBriefingLine(parts: string[]): string {
  const whole = parts.join(SEPARATOR);
  if (codePoints(whole) <= BRIEFING_MAX_CHARS) return whole;
  for (let kept = parts.length - 1; ; kept--) {
    const line = [...parts.slice(0, kept), `외 ${parts.length - kept}개 카테고리도 목표의 80%를 넘음`].join(SEPARATOR);
    if (kept === 0 || codePoints(line) <= BRIEFING_MAX_CHARS) return line;
  }
}
