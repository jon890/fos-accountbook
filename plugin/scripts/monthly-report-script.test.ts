import { afterEach, expect, test } from "bun:test";
import { mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { AccountbookClient } from "../src/client.ts";
import { AccountbookTools } from "../src/tools.ts";

// 월 리포트 참조 문서의 계산 스크립트를 그대로 꺼내 입력 줄만 fixture 로 바꿔 실행한다.
// 금액과 이름은 모두 예시 값이다. 기대값은 스펙의 산식으로 계산해 적었다.

const START = "# --- 입력 시작 ---";
const END = "# --- 입력 끝 ---";
const reference = readFileSync(
  join(import.meta.dir, "../skills/accountbook-api/references/monthly-report.md"),
  "utf8",
);
const blocks = [...reference.matchAll(/```python\n([\s\S]*?)\n```/g)].map((match) => match[1]);
const source = blocks[0] ?? "";

const uuid = (n: number) => `00000000-0000-4000-8000-${String(n).padStart(12, "0")}`;
type Category = { uuid: string; name: string; excluded: boolean };
const FOOD: Category = { uuid: uuid(1), name: "식비", excluded: false };
const CAFE: Category = { uuid: uuid(2), name: "카페", excluded: false };
const HOUSE: Category = { uuid: uuid(3), name: "주거", excluded: false };
const PHONE: Category = { uuid: uuid(4), name: "통신", excluded: false };
const GIFT: Category = { uuid: uuid(5), name: "경조사", excluded: true };
const HOBBY: Category = { uuid: uuid(6), name: "취미", excluded: false };
const FIXED_ITEM = uuid(101);
const HOBBY_ITEM = uuid(102);

let rowSeq = 1000;
type Row = Record<string, unknown>;
function expense(
  amount: number,
  category: Category,
  options: {
    id?: string;
    transactionExcluded?: boolean;
    recurring?: boolean;
    refund?: number;
  } = {},
): Row {
  const id = options.id ?? uuid(++rowSeq);
  const excludeFromBudget = options.transactionExcluded ?? false;
  const recurringExpenseUuid = options.recurring ? uuid(900) : null;
  const refundAmount = options.refund ?? 0;
  return {
    uuid: id,
    date: "2026-09-15T12:00:00",
    amount,
    categoryName: category.name,
    categoryUuid: category.uuid,
    userUuid: uuid(500),
    description: "예시 지출",
    recurringExpenseUuid,
    excludeFromBudget,
    categoryExcludeFromBudget: category.excluded,
    countsTowardBudget: !excludeFromBudget && !category.excluded && recurringExpenseUuid === null,
    refundAmount,
    refundedOn: refundAmount > 0 ? "2026-10-05" : null,
    netAmount: amount - refundAmount,
  };
}
const income = (amount: number): Row => ({
  uuid: uuid(++rowSeq),
  date: "2026-09-25T12:00:00",
  amount,
  categoryName: "급여",
  categoryUuid: uuid(7),
  userUuid: uuid(500),
  description: "예시 수입",
  excludeFromBudget: false,
});

const MONTH = "2026-09";
const PREVIOUS_MONTH = "2026-08";
type Period = { from: string; to: string };
const SEPTEMBER: Period = { from: "2026-09-01", to: "2026-09-30" };
const AUGUST: Period = { from: "2026-08-01", to: "2026-08-31" };

type Line = { spent: number; limit: number };
type Item = { uuid: string; name: string; limit: number; spent: number; categories: Category[] };
function budget(total: Line, living: Line, items: Item[], allocationExceeded = false) {
  return {
    month: MONTH,
    total,
    living,
    allocationExceeded,
    items: items.map((item) => ({
      uuid: item.uuid,
      name: item.name,
      limit: item.limit,
      spent: item.spent,
      categories: item.categories.map((category) => ({ uuid: category.uuid, name: category.name })),
    })),
  };
}
const fixedItem = (limit: number, spent: number): Item => ({
  uuid: FIXED_ITEM,
  name: "고정비",
  limit,
  spent,
  categories: [HOUSE, PHONE],
});
const hobbyItem = (limit: number, spent: number): Item => ({
  uuid: HOBBY_ITEM,
  name: "취미생활",
  limit,
  spent,
  categories: [HOBBY],
});

const directories: string[] = [];
afterEach(() => {
  for (const directory of directories.splice(0))
    rmSync(directory, { recursive: true, force: true });
});

type Month = {
  expenses: Row[];
  incomes?: Row[];
  budget?: unknown;
  count?: number;
  expensesPeriod?: Period;
  incomesPeriod?: Period;
};
type Input = Month & {
  month?: string | null;
  previous?: Month;
  oneOffUuids?: string[];
  inProgress?: boolean;
  budgetText?: string;
  review?: {
    runAt: string;
    older?: [Row[], Row[]];
    asOf?: { month: string; at: string; tracked: boolean; total: string | null };
    previousRunAt?: string | null;
    previousAsOf?: unknown;
    progress?: unknown;
  };
};

function run(input: Input) {
  const directory = mkdtempSync(join(tmpdir(), "accountbook-monthly-report-"));
  directories.push(directory);
  let fileSeq = 0;
  const file = (rows: Row[], period: Period, count?: number) => {
    const path = join(directory, `rows-${fileSeq++}.jsonl`);
    writeFileSync(path, rows.map((row) => JSON.stringify(row) + "\n").join(""));
    return { file: path, count: count ?? rows.length, from: period.from, to: period.to };
  };
  const month = (value: Month, period: Period) => ({
    expenses: file(value.expenses, value.expensesPeriod ?? period, value.count),
    incomes: file(value.incomes ?? [], value.incomesPeriod ?? period),
  });
  const params = {
    month: input.month === undefined ? MONTH : input.month,
    ...month(input, SEPTEMBER),
    previous: input.previous
      ? { ...month(input.previous, AUGUST), budget: input.previous.budget ?? null }
      : null,
    budget: "__BUDGET__",
    oneOffUuids: input.oneOffUuids ?? [],
    inProgress: input.inProgress ?? false,
    ...(input.review && { review: {
      ...input.review,
      olderExpenses: [
        file(input.review.older?.[0] ?? [], { from: "2026-07-01", to: "2026-07-31" }),
        file(input.review.older?.[1] ?? [], { from: "2026-06-01", to: "2026-06-30" }),
      ],
      asOf: input.review.asOf ?? asOf(input.review.runAt, null),
    } }),
  };
  // 도구 결과 JSON 을 글자 그대로 붙이는 경우를 재현하려고 budget 자리는 문자열로 끼운다.
  const budgetText = input.budgetText ?? JSON.stringify(input.budget ?? null);
  const paramsText = JSON.stringify(params).replace('"__BUDGET__"', budgetText);
  const [head, rest] = source.split(START);
  const [, tail] = rest.split(END);
  const script = `${head}${START}\nPARAMS = json.loads(r'''${paramsText}''')\n${END}${tail}`;
  const scriptPath = join(directory, "report.py");
  writeFileSync(scriptPath, script);
  const result = Bun.spawnSync(["python3", "-I", scriptPath], { cwd: directory });
  const stdout = result.stdout.toString();
  const stderr = result.stderr.toString();
  return { exitCode: result.exitCode, stdout, stderr };
}

function report(input: Input) {
  const result = run(input);
  if (result.exitCode !== 0) throw new Error(`스크립트 실패(${result.exitCode}): ${result.stderr}`);
  return JSON.parse(result.stdout);
}

const line = (output: any, name: string) => {
  const found = output.lines.find((entry: any) => entry.name === name);
  if (!found) throw new Error(`${name} 줄이 없습니다: ${JSON.stringify(output.lines)}`);
  return found;
};
const reduction = (output: any, name: string) =>
  output.reductions.find((entry: any) => entry.name === name);
const shares = (entry: any) =>
  entry.categories.map((category: any) => [
    category.categoryName,
    category.amount,
    category.reduction,
    category.target,
  ]);

test("참조 문서에 python 블록이 하나 있고 입력 표지가 한 번씩 있다", () => {
  expect(blocks).toHaveLength(1);
  expect(source.split(START)).toHaveLength(2);
  expect(source.split(END)).toHaveLength(2);
  const input = source.split(START)[1].split(END)[0].trim();
  expect(input.startsWith("PARAMS = json.loads(r'''")).toBe(true);
  expect(input.split("\n")).toHaveLength(1);
});

test("한도 안이면 모든 줄의 초과가 0 이고 배분이 없다", () => {
  const output = report({
    expenses: [
      expense(300000, FOOD),
      expense(50000, CAFE),
      expense(500000, HOUSE),
      expense(100000, HOBBY),
    ],
    incomes: [income(3000000)],
    budget: budget({ spent: 950000, limit: 2000000 }, { spent: 350000, limit: 1200000 }, [
      fixedItem(600000, 500000),
      hobbyItem(200000, 100000),
    ]),
  });
  expect(output.totalExpense).toBe(950000);
  expect(output.totalIncome).toBe(3000000);
  expect(output.balance).toBe(2050000);
  expect(output.lines.map((entry: any) => [entry.name, entry.over, entry.remaining])).toEqual([
    ["예산", 0, 1050000],
    ["생활비", 0, 850000],
    ["고정비", 0, 100000],
    ["취미생활", 0, 100000],
  ]);
  expect(output.reductions).toEqual([]);
  expect(output.checks.every((check: any) => check.match)).toBe(true);
});

test("생활비와 항목이 함께 초과하면 줄마다 배분하고 예산 줄은 배분하지 않는다", () => {
  const output = report({
    expenses: [
      expense(600000, FOOD),
      expense(200000, CAFE),
      expense(700000, HOUSE),
      expense(50000, HOBBY),
    ],
    budget: budget({ spent: 1550000, limit: 1200000 }, { spent: 800000, limit: 500000 }, [
      fixedItem(600000, 700000),
      hobbyItem(100000, 50000),
    ]),
  });
  expect(line(output, "예산").over).toBe(350000);
  expect(output.reductions.map((entry: any) => [entry.name, entry.over, entry.base])).toEqual([
    ["생활비", 300000, 800000],
    ["고정비", 100000, 700000],
  ]);
  // 300000 × 600000 ÷ 800000 = 225000, 300000 × 200000 ÷ 800000 = 75000
  expect(shares(reduction(output, "생활비"))).toEqual([
    ["식비", 600000, 225000, 375000],
    ["카페", 200000, 75000, 125000],
  ]);
  expect(shares(reduction(output, "고정비"))).toEqual([["주거", 700000, 100000, 600000]]);
});

test("월 예산이 있고 생활비 한도가 0 이면 생활비 사용액 전부가 초과다", () => {
  const output = report({
    expenses: [expense(30000, FOOD), expense(500000, HOUSE)],
    budget: budget({ spent: 530000, limit: 600000 }, { spent: 30000, limit: 0 }, [
      fixedItem(600000, 500000),
    ]),
  });
  expect(line(output, "생활비")).toMatchObject({
    limit: 0,
    limitApplies: true,
    over: 30000,
    remaining: 0,
  });
  expect(shares(reduction(output, "생활비"))).toEqual([["식비", 30000, 30000, 0]]);
});

test("생활비 초과는 생활비 행 카테고리에만 천 원 단위로 올려 배분한다", () => {
  const output = report({
    expenses: [
      expense(123456, FOOD),
      expense(76544, CAFE),
      expense(400000, HOUSE),
      expense(50000, GIFT),
      expense(10000, FOOD, { transactionExcluded: true }),
    ],
    budget: budget({ spent: 600000, limit: 1000000 }, { spent: 200000, limit: 150000 }, [
      fixedItem(500000, 400000),
    ]),
  });
  expect(output.reductions).toHaveLength(1);
  const living = reduction(output, "생활비");
  expect(living.over).toBe(50000);
  expect(living.base).toBe(200000);
  // 50000 × 123456 ÷ 200000 = 30864 → 31000, 50000 × 76544 ÷ 200000 = 19136 → 20000
  expect(shares(living)).toEqual([
    ["식비", 123456, 31000, 92456],
    ["카페", 76544, 20000, 56544],
  ]);
});

test("항목 초과는 반복지출 생성분을 넣고 거래 제외분을 빼서 그 항목 카테고리로 배분한다", () => {
  const output = report({
    expenses: [
      expense(300000, HOUSE, { recurring: true }),
      expense(100000, PHONE),
      expense(20000, PHONE, { transactionExcluded: true }),
      expense(100000, FOOD),
    ],
    budget: budget({ spent: 200000, limit: 1000000 }, { spent: 100000, limit: 400000 }, [
      fixedItem(300000, 400000),
    ]),
  });
  expect(output.checks.every((check: any) => check.match)).toBe(true);
  expect(output.reductions).toHaveLength(1);
  const fixed = reduction(output, "고정비");
  expect([fixed.over, fixed.base]).toEqual([100000, 400000]);
  // 100000 × 300000 ÷ 400000 = 75000, 100000 × 100000 ÷ 400000 = 25000
  expect(shares(fixed)).toEqual([
    ["주거", 300000, 75000, 225000],
    ["통신", 100000, 25000, 75000],
  ]);
});

test("예산 줄만 초과하면 예산 합계 행 전체로 배분한다", () => {
  const output = report({
    expenses: [
      expense(400000, FOOD),
      expense(200000, CAFE),
      expense(500000, HOBBY),
      expense(30000, GIFT),
      expense(300000, HOUSE, { recurring: true }),
    ],
    budget: budget({ spent: 1100000, limit: 1000000 }, { spent: 600000, limit: 1000000 }, [
      hobbyItem(0, 500000),
    ]),
  });
  expect(line(output, "생활비").over).toBe(0);
  expect(line(output, "취미생활")).toMatchObject({ limitApplies: false, over: 0, remaining: null });
  expect(output.reductions).toHaveLength(1);
  const total = reduction(output, "예산");
  expect([total.over, total.base]).toEqual([100000, 1100000]);
  // 100000 × 500000 ÷ 1100000 = 45454.5… → 46000
  // 100000 × 400000 ÷ 1100000 = 36363.6… → 37000
  // 100000 × 200000 ÷ 1100000 = 18181.8… → 19000
  expect(shares(total)).toEqual([
    ["취미", 500000, 46000, 454000],
    ["식비", 400000, 37000, 363000],
    ["카페", 200000, 19000, 181000],
  ]);
});

test("월 예산이 0 이면 예산과 생활비는 판정하지 않고 한도 있는 항목만 판정한다", () => {
  const output = report({
    expenses: [expense(200000, FOOD), expense(150000, HOBBY)],
    budget: budget({ spent: 350000, limit: 0 }, { spent: 200000, limit: 0 }, [
      hobbyItem(100000, 150000),
    ]),
  });
  expect(line(output, "예산")).toMatchObject({ limitApplies: false, over: 0, remaining: null });
  expect(line(output, "생활비")).toMatchObject({ limitApplies: false, over: 0, remaining: null });
  expect(line(output, "취미생활")).toMatchObject({ limitApplies: true, over: 50000, remaining: 0 });
  expect(output.reductions.map((entry: any) => entry.name)).toEqual(["취미생활"]);
  expect(shares(reduction(output, "취미생활"))).toEqual([["취미", 150000, 50000, 100000]]);
});

test.each([
  ["일치", { total: 300000, living: 100000, fixed: 200000 }, []],
  ["합계 불일치", { total: 310000, living: 100000, fixed: 200000 }, ["예산"]],
  ["생활비 불일치", { total: 300000, living: 90000, fixed: 200000 }, ["생활비"]],
  ["항목 불일치", { total: 300000, living: 100000, fixed: 210000 }, ["고정비"]],
] as const)("대조 %s", (_, server, mismatched) => {
  const output = report({
    expenses: [expense(100000, FOOD), expense(200000, HOUSE)],
    budget: budget(
      { spent: server.total, limit: 1000000 },
      { spent: server.living, limit: 500000 },
      [fixedItem(500000, server.fixed)],
    ),
  });
  expect(
    output.checks.map((check: any) => [check.name, check.file, check.server, check.match]),
  ).toEqual([
    ["예산", 300000, server.total, !(mismatched as readonly string[]).includes("예산")],
    ["생활비", 100000, server.living, !(mismatched as readonly string[]).includes("생활비")],
    ["고정비", 200000, server.fixed, !(mismatched as readonly string[]).includes("고정비")],
  ]);
  // 한도 판정은 서버 값으로 한다.
  expect(line(output, "예산").spent).toBe(server.total);
  expect(line(output, "생활비").spent).toBe(server.living);
  expect(line(output, "고정비").spent).toBe(server.fixed);
});

test("예산에서 빠진 금액은 겹친 사유 가운데 앞 사유 하나로만 센다", () => {
  const output = report({
    expenses: [
      expense(10000, FOOD, { transactionExcluded: true, recurring: true }),
      expense(20000, GIFT, { transactionExcluded: true }),
      expense(30000, GIFT, { recurring: true }),
      expense(40000, HOUSE, { recurring: true }),
      expense(50000, FOOD),
    ],
    budget: null,
  });
  expect(output.budgetExcluded).toEqual({ transaction: 30000, category: 30000, recurring: 40000 });
  expect(output.totalExpense).toBe(150000);
  expect(line(output, "예산").spent).toBe(50000);
});

test("일회성으로 확인한 지출을 빼면 초과가 사라진다", () => {
  const oneOff = uuid(700);
  const input = {
    expenses: [
      expense(100000, FOOD, { id: oneOff }),
      expense(50000, FOOD),
      expense(30000, CAFE),
      expense(200000, HOUSE),
    ],
    budget: budget({ spent: 380000, limit: 1000000 }, { spent: 180000, limit: 120000 }, [
      fixedItem(300000, 200000),
    ]),
  };
  const before = report(input);
  expect(line(before, "생활비").over).toBe(60000);
  expect(before.reductions).toHaveLength(1);

  const after = report({ ...input, oneOffUuids: [oneOff] });
  expect(line(after, "예산")).toMatchObject({ spent: 280000, over: 0, remaining: 720000 });
  expect(line(after, "생활비")).toMatchObject({ spent: 80000, over: 0, remaining: 40000 });
  expect(line(after, "고정비").spent).toBe(200000);
  expect(after.reductions).toEqual([]);
  expect(after.oneOffRemoved).toEqual([
    { uuid: oneOff, amount: 100000, categoryName: "식비", lines: ["예산", "생활비"] },
  ]);
  // 대조와 총액은 일회성 제외 전 값이다.
  expect(after.checks.map((check: any) => [check.name, check.file, check.match])).toEqual([
    ["예산", 380000, true],
    ["생활비", 180000, true],
    ["고정비", 200000, true],
  ]);
  expect(after.totalExpense).toBe(380000);
  expect(after.budgetCategories).toEqual([
    { categoryUuid: HOUSE.uuid, categoryName: "주거", amount: 200000 },
    { categoryUuid: FOOD.uuid, categoryName: "식비", amount: 50000 },
    { categoryUuid: CAFE.uuid, categoryName: "카페", amount: 30000 },
  ]);
});

test("진행 중인 달은 배분 없이 남은 한도를 보인다", () => {
  const output = report({
    expenses: [
      expense(600000, FOOD),
      expense(200000, CAFE),
      expense(700000, HOUSE),
      expense(50000, HOBBY),
    ],
    budget: budget({ spent: 1550000, limit: 1200000 }, { spent: 800000, limit: 500000 }, [
      fixedItem(600000, 700000),
      hobbyItem(100000, 50000),
    ]),
    inProgress: true,
  });
  expect(output.inProgress).toBe(true);
  expect(output.reductions).toEqual([]);
  expect(line(output, "생활비")).toMatchObject({ over: 300000, remaining: 0 });
  expect(line(output, "취미생활")).toMatchObject({ over: 0, remaining: 50000 });
});

test("예산을 읽지 못하면 파일 기준 예산 대상 금액만 내고 한도를 판정하지 않는다", () => {
  const output = report({
    expenses: [
      expense(100000, FOOD),
      expense(20000, GIFT),
      expense(50000, HOUSE, { recurring: true }),
    ],
    budget: null,
  });
  expect(output.lines).toEqual([
    {
      line: "budget",
      uuid: null,
      name: "예산",
      spent: 100000,
      limit: null,
      limitApplies: false,
      over: 0,
      remaining: null,
    },
  ]);
  expect(output.checks).toEqual([]);
  expect(output.reductions).toEqual([]);
  expect(output.allocationExceeded).toBeNull();
  expect(output.budgetCategories).toEqual([
    { categoryUuid: FOOD.uuid, categoryName: "식비", amount: 100000 },
  ]);
});

test("서버 금액에 원 미만이 있으면 실패한다", () => {
  const result = run({
    expenses: [expense(1000, FOOD)],
    budget: budget({ spent: 1000.5, limit: 100000 }, { spent: 1000, limit: 100000 }, []),
  });
  expect(result.exitCode).not.toBe(0);
  expect(result.stderr).toContain("원 단위 정수가 아닙니다");
  expect(result.stdout).toBe("");
});

test("false 와 null 이 든 도구 결과 JSON 을 그대로 붙여도 실행된다", () => {
  const unknownCategory = uuid(99);
  const budgetText = `{"month":"2026-09","total":{"spent":350000.0,"limit":1800000.0},"living":{"spent":150000,"limit":1200000},"allocationExceeded":false,"items":[{"uuid":"${FIXED_ITEM}","name":"고정비","limit":600000,"spent":200000,"categories":[{"uuid":"${HOUSE.uuid}","name":"주거"},{"uuid":"${unknownCategory}","name":null}]}]}`;
  const output = report({
    expenses: [expense(150000, FOOD), expense(200000, HOUSE)],
    budgetText,
  });
  expect(output.allocationExceeded).toBe(false);
  expect(line(output, "예산")).toMatchObject({ spent: 350000, limit: 1800000, remaining: 1450000 });
  expect(output.checks.every((check: any) => check.match)).toBe(true);
});

test("전월 대비는 양쪽 서버 값을 비교하고 한쪽이 없으면 양쪽 파일 분류 값을 비교한다", () => {
  const current = {
    expenses: [
      expense(300000, FOOD),
      expense(50000, CAFE),
      expense(500000, HOUSE),
      expense(100000, HOBBY),
    ],
    incomes: [income(3000000)],
  };
  const previousMonth = {
    expenses: [expense(200000, FOOD), expense(500000, HOUSE), expense(50000, HOBBY)],
    incomes: [income(2800000)],
  };
  const items = (fixed: number, hobby: number) => [
    fixedItem(600000, fixed),
    hobbyItem(200000, hobby),
  ];

  // 앞 달 서버 합계는 파일(750000)과 일부러 다르게 둬서 서버 값을 썼는지 본다.
  const server = report({
    ...current,
    budget: budget(
      { spent: 950000, limit: 2000000 },
      { spent: 350000, limit: 1200000 },
      items(500000, 100000),
    ),
    previous: {
      ...previousMonth,
      budget: {
        ...budget(
          { spent: 760000, limit: 2000000 },
          { spent: 210000, limit: 1200000 },
          items(500000, 50000),
        ),
        month: PREVIOUS_MONTH,
      },
    },
  }).comparison;
  expect(server.totalExpense).toEqual({ current: 950000, previous: 750000, diff: 200000 });
  expect(server.totalIncome).toEqual({ current: 3000000, previous: 2800000, diff: 200000 });
  expect(server.balance).toEqual({ current: 2050000, previous: 2050000, diff: 0 });
  expect(server.budgetSource).toBe("server");
  expect(
    server.lines.map((entry: any) => [entry.name, entry.current, entry.previous, entry.diff]),
  ).toEqual([
    ["예산", 950000, 760000, 190000],
    ["생활비", 350000, 210000, 140000],
    ["고정비", 500000, 500000, 0],
    ["취미생활", 100000, 50000, 50000],
  ]);
  expect(
    server.budgetCategories.map((entry: any) => [
      entry.categoryName,
      entry.current,
      entry.previous,
      entry.diff,
    ]),
  ).toEqual([
    ["주거", 500000, 500000, 0],
    ["식비", 300000, 200000, 100000],
    ["취미", 100000, 50000, 50000],
    ["카페", 50000, 0, 50000],
  ]);

  // 대상 달 서버 합계(960000)는 파일(950000)과 다르지만 앞 달 예산이 없으니 양쪽 모두 파일 값이다.
  const file = report({
    ...current,
    budget: budget(
      { spent: 960000, limit: 2000000 },
      { spent: 350000, limit: 1200000 },
      items(500000, 100000),
    ),
    previous: { ...previousMonth, budget: null },
  }).comparison;
  expect(file.budgetSource).toBe("file");
  expect(
    file.lines.map((entry: any) => [entry.name, entry.current, entry.previous, entry.diff]),
  ).toEqual([
    ["예산", 950000, 750000, 200000],
    ["생활비", 350000, 200000, 150000],
    ["고정비", 500000, 500000, 0],
    ["취미생활", 100000, 50000, 50000],
  ]);
});

test("파일의 행 수가 목록 응답과 다르면 실패한다", () => {
  const result = run({
    expenses: [expense(1000, FOOD), expense(2000, CAFE)],
    count: 3,
    budget: null,
  });
  expect(result.exitCode).not.toBe(0);
  expect(result.stderr).toContain("행 수가 목록 응답과 다릅니다");
  expect(result.stdout).toBe("");
});

test("일회성으로 뺀 금액이 서버 사용액보다 크면 사용액을 0 으로 막고 남은 한도는 한도 전체다", () => {
  const oneOff = uuid(701);
  const output = report({
    expenses: [expense(100000, FOOD, { id: oneOff })],
    // 파일(100000)이 서버(40000)보다 큰 불일치 상태다.
    budget: budget({ spent: 40000, limit: 1000000 }, { spent: 40000, limit: 500000 }, []),
    oneOffUuids: [oneOff],
  });
  expect(
    output.checks.map((check: any) => [check.name, check.file, check.server, check.match]),
  ).toEqual([
    ["예산", 100000, 40000, false],
    ["생활비", 100000, 40000, false],
  ]);
  expect(
    output.lines.map((entry: any) => [entry.name, entry.spent, entry.over, entry.remaining]),
  ).toEqual([
    ["예산", 0, 0, 1000000],
    ["생활비", 0, 0, 500000],
  ]);
  expect(output.reductions).toEqual([]);
});

test("예산 제외 카테고리가 예산 항목에 속하면 항목에는 들어가고 예산 합계와 생활비에는 빠진다", () => {
  const giftItem: Item = {
    uuid: uuid(103),
    name: "경조사비",
    limit: 50000,
    spent: 80000,
    categories: [GIFT],
  };
  const output = report({
    expenses: [expense(80000, GIFT), expense(100000, FOOD)],
    budget: budget({ spent: 100000, limit: 1000000 }, { spent: 100000, limit: 200000 }, [
      giftItem,
    ]),
  });
  expect(output.checks.map((check: any) => [check.name, check.file, check.match])).toEqual([
    ["예산", 100000, true],
    ["생활비", 100000, true],
    ["경조사비", 80000, true],
  ]);
  expect(output.budgetExcluded).toEqual({ transaction: 0, category: 80000, recurring: 0 });
  expect(output.budgetCategories).toEqual([
    { categoryUuid: FOOD.uuid, categoryName: "식비", amount: 100000 },
  ]);
  expect(line(output, "경조사비")).toMatchObject({ spent: 80000, over: 30000, remaining: 0 });
  expect(output.reductions.map((entry: any) => [entry.name, entry.over, entry.base])).toEqual([
    ["경조사비", 30000, 80000],
  ]);
  expect(shares(reduction(output, "경조사비"))).toEqual([["경조사", 80000, 30000, 50000]]);
});

const period = (from: string, to: string): Period => ({ from, to });

test.each([
  [
    "1월의 앞 달은 전년 12월",
    "2026-01",
    period("2026-01-01", "2026-01-31"),
    period("2025-12-01", "2025-12-31"),
  ],
  [
    "윤년 2월은 29일까지",
    "2028-02",
    period("2028-02-01", "2028-02-29"),
    period("2028-01-01", "2028-01-31"),
  ],
] as const)("기간 확인: %s", (_, month, current, previous) => {
  const output = report({
    month,
    expenses: [expense(1000, FOOD)],
    expensesPeriod: current,
    incomesPeriod: current,
    budget: null,
    previous: { expenses: [], expensesPeriod: previous, incomesPeriod: previous, budget: null },
  });
  expect(output.totalExpense).toBe(1000);
  expect(output.comparison.totalExpense).toEqual({ current: 1000, previous: 0, diff: 1000 });
});

const emptyBudget = (month: string) => ({
  ...budget({ spent: 0, limit: 0 }, { spent: 0, limit: 0 }, []),
  month,
});
const WRONG_FORMAT = "YYYY-MM 형식이 아닙니다";
const WRONG_PERIOD = "1일부터 말일까지가 아닙니다";
const WRONG_BUDGET = "예산 결과의 달이";

test.each<[string, Partial<Input>, string]>([
  ["month 가 없음", { month: null }, WRONG_FORMAT],
  ["month 형식이 틀림", { month: "2026-9" }, WRONG_FORMAT],
  [
    "대상 달 지출 파일이 2일부터",
    { expensesPeriod: period("2026-09-02", "2026-09-30") },
    WRONG_PERIOD,
  ],
  [
    "대상 달 수입 파일이 29일까지",
    { incomesPeriod: period("2026-09-01", "2026-09-29") },
    WRONG_PERIOD,
  ],
  [
    "앞 달 자리에 대상 달 파일",
    { previous: { expenses: [], expensesPeriod: SEPTEMBER, budget: null } },
    WRONG_PERIOD,
  ],
  ["예산 결과가 앞 달", { budget: emptyBudget(PREVIOUS_MONTH) }, WRONG_BUDGET],
  [
    "앞 달 예산 결과가 대상 달",
    { previous: { expenses: [], budget: emptyBudget(MONTH) } },
    WRONG_BUDGET,
  ],
])("기간이 맞지 않으면 실패한다: %s", (_, override, message) => {
  const result = run({ expenses: [expense(1000, FOOD)], budget: null, ...override });
  expect(result.exitCode).not.toBe(0);
  expect(result.stderr).toContain(message);
  expect(result.stdout).toBe("");
});

const RUN_AT = "2026-09-15T15:00:00Z"; // 한국 시간 16일 00:00
const asOf = (at: string, total: string | null, month = MONTH) => ({
  month, at, total, tracked: total !== null,
});

test("예산 안에서도 평소의 1.5배를 넘은 항목에 제안하고 경계값과 평소 0원은 제외한다", () => {
  const output = report({
    expenses: [expense(19_001, FOOD), expense(15_000, CAFE), expense(50_000, HOBBY)],
    previous: { expenses: [expense(12_001, FOOD), expense(10_000, CAFE), expense(1_000, HOBBY)] },
    budget: budget({ spent: 84_001, limit: 100_000 }, { spent: 84_001, limit: 100_000 }, []),
    review: {
      runAt: RUN_AT,
      older: [
        [expense(10_000, FOOD), expense(10_000, CAFE)],
        [expense(8_000, FOOD), expense(10_000, CAFE)],
      ],
    },
  });
  expect(output.inProgress).toBe(true);
  expect(output.review.goalMonth).toBe("2026-10");
  expect(output.review.proposals).toEqual([{
    categoryUuid: FOOD.uuid, categoryName: FOOD.name, current: 19_001, previous: 10_000,
    diff: 9_001, ratio: "1.9", aboveUsual: true, target: 10_000, overBudgetLine: false,
  }]);
  expect(output.review.usual.find((entry: any) => entry.categoryUuid === CAFE.uuid))
    .toMatchObject({ ratio: "1.5", aboveUsual: false });
  expect(output.review.usual.find((entry: any) => entry.categoryUuid === HOBBY.uuid))
    .toMatchObject({ previous: 0, aboveUsual: false });
});

test("평소 금액은 지출이 있던 달만 사용하고 두 달 평균의 원 미만을 버린다", () => {
  const current = {
    expenses: [expense(25_000, FOOD), expense(30_000, HOBBY)],
    previous: { expenses: [expense(10_001, FOOD)] },
  };
  const one = report({ ...current, review: { runAt: RUN_AT } }).review;
  expect(one.proposals.map((p: any) => [p.categoryUuid, p.previous, p.target]))
    .toEqual([[FOOD.uuid, 10_001, 11_000]]);
  const two = report({
    ...current, review: { runAt: RUN_AT, older: [[expense(12_002, FOOD)], []] },
  }).review;
  expect(two.proposals.map((p: any) => [p.categoryUuid, p.previous, p.target]))
    .toEqual([[FOOD.uuid, 11_001, 12_000]]);
  const none = report({ ...current, previous: { expenses: [] }, review: { runAt: RUN_AT } }).review;
  expect(none.proposals).toEqual([]);
  expect(none.usual.every((entry: any) => entry.previous === null)).toBe(true);
});

test("항목 초과 목표는 예산 대상 지출만으로 배분하고 일회성 확인 뒤 다시 계산한다", () => {
  const oneOff = uuid(801);
  const input = {
    expenses: [
      expense(100_000, HOUSE, { recurring: true }), expense(30_000, GIFT),
      expense(20_000, PHONE), expense(30_000, PHONE, { id: oneOff }),
    ],
    previous: { expenses: [expense(5_001, PHONE)] },
    review: { runAt: RUN_AT, asOf: asOf(RUN_AT, "50000.00") },
    budget: budget({ spent: 50_000, limit: 100_000 }, { spent: 0, limit: 50_000 }, [{
      ...fixedItem(150_000, 180_000), categories: [HOUSE, PHONE, GIFT],
    }]),
  };
  const before = report(input);
  expect(before.reductions[0].categories.map((p: any) => p.categoryUuid))
    .toEqual([HOUSE.uuid, PHONE.uuid, GIFT.uuid]);
  expect(before.review.proposals).toEqual([expect.objectContaining({
    categoryUuid: PHONE.uuid, current: 50_000, target: 6_000, overBudgetLine: true,
  })]);
  const onlyOverspent = report({ ...input, previous: { expenses: [] } }).review;
  expect(onlyOverspent.proposals).toEqual([expect.objectContaining({
    categoryUuid: PHONE.uuid, current: 50_000, target: 20_000, overBudgetLine: true,
  })]);
  const after = report({ ...input, oneOffUuids: [oneOff] });
  expect(after.reductions).toEqual([]);
  expect(after.review.proposals).toEqual([expect.objectContaining({
    categoryUuid: PHONE.uuid, current: 20_000, target: 6_000, overBudgetLine: false,
  })]);
  expect(after.review.budgetTotal).toBe("50000.00");
});

test("시각 합계의 0.01원과 바로 앞 리뷰의 차이를 보존하며 목표 진행은 그대로 전달한다", () => {
  const previous = "2026-08-31T20:00:00+09:00";
  const progress = { month: MONTH, version: 1, items: [{ goal: "10000", spent: "10000.01", over: "0.01" }] };
  const review = {
    runAt: RUN_AT,
    asOf: asOf(RUN_AT, "10000.01"),
    previousRunAt: previous,
    previousAsOf: { now: asOf(RUN_AT, "20000.11", PREVIOUS_MONTH), then: asOf(previous, "20000.10", PREVIOUS_MONTH) },
    progress,
  };
  const input = {
    expenses: [expense(10_000, CAFE)], previous: { expenses: [] },
    budget: budget({ spent: 10_000, limit: 10_000 }, { spent: 10_000, limit: 10_000 }, []),
  };
  const output = report({ ...input, review });
  expect(output.review).toMatchObject({
    asOf: { current: "10000.01", previous: 10_000, diff: "0.01" },
    previousChange: { diff: "0.01" }, progress, budgetTotal: "10000.01",
  });
  expect(line(output, "예산").over).toBe("0.01");
  for (const changed of [
    { previousRunAt: "2026-07-31T20:00:00+09:00" },
    { previousRunAt: null },
    { previousAsOf: { ...review.previousAsOf, then: asOf(previous, null, PREVIOUS_MONTH) } },
  ]) {
    expect(report({ ...input, review: { ...review, ...changed } }).review.previousChange).toBeNull();
  }
  expect(report({ ...input, review: { ...review, asOf: asOf(RUN_AT, null) } }).review)
    .toMatchObject({ asOf: { current: null, previous: 10_000, diff: null }, budgetTotal: 10_000 });
});

test.each([
  ["2026-09-16T00:00:00+09:00", true],
  ["2026-10-01T00:00:00+09:00", false],
  ["2026-10-15T23:59:59+09:00", false],
] as const)("한국 시각 %s의 리뷰 달을 계산한다", (runAt, inProgress) => {
  const output = report({ expenses: [], previous: { expenses: [] }, review: { runAt } });
  expect(output.inProgress).toBe(inProgress);
  expect(output.review.goalMonth).toBe("2026-10");
});

test("리뷰 달과 기준 시각이 다른 데이터를 거절한다", () => {
  const base = { expenses: [], previous: { expenses: [] } };
  expect(run({ ...base, review: { runAt: "2026-09-15T23:59:59+09:00" } }).stderr)
    .toContain("실행 시각의 리뷰할 달이 month 와 다릅니다");
  expect(run({ ...base, review: { runAt: RUN_AT, asOf: asOf("2026-09-16T00:01:00+09:00", "0") } }).stderr)
    .toContain("합계의 달 또는 시각이 요청과 다릅니다");
});

test("환급이 있는 달은 총지출, 카테고리, 대조, 예산 제외, 배분, 전월 대비를 모두 실부담액으로 낸다", () => {
  const oneOff = uuid(810);
  const input = {
    expenses: [
      expense(69_200, FOOD, { refund: 49_200 }),
      expense(100_000, CAFE, { id: oneOff, refund: 40_000 }),
      expense(300_000, HOUSE, { recurring: true, refund: 100_000 }),
      expense(50_000, GIFT, { refund: 20_000 }),
      expense(30_000, FOOD, { transactionExcluded: true, refund: 10_000 }),
    ],
    incomes: [income(1_000_000)],
    budget: budget({ spent: 80_000, limit: 1_000_000 }, { spent: 80_000, limit: 40_000 }, [
      fixedItem(150_000, 200_000),
    ]),
    previous: { expenses: [expense(50_000, FOOD, { refund: 50_000 })] },
  };
  const output = report(input);
  // 20000 + 60000 + 200000 + 30000 + 20000
  expect(output.totalExpense).toBe(330_000);
  expect(output.balance).toBe(670_000);
  expect(output.categories.map((entry: any) => [entry.categoryName, entry.amount])).toEqual([
    ["주거", 200_000],
    ["카페", 60_000],
    ["식비", 40_000],
    ["경조사", 30_000],
  ]);
  expect(output.checks.map((check: any) => [check.name, check.file, check.match])).toEqual([
    ["예산", 80_000, true],
    ["생활비", 80_000, true],
    ["고정비", 200_000, true],
  ]);
  expect(output.budgetExcluded).toEqual({ transaction: 20_000, category: 30_000, recurring: 200_000 });
  // 40000 × 60000 ÷ 80000 = 30000, 40000 × 20000 ÷ 80000 = 10000
  expect(shares(reduction(output, "생활비"))).toEqual([
    ["카페", 60_000, 30_000, 30_000],
    ["식비", 20_000, 10_000, 10_000],
  ]);
  expect(shares(reduction(output, "고정비"))).toEqual([["주거", 200_000, 50_000, 150_000]]);
  expect(output.comparison.totalExpense).toEqual({ current: 330_000, previous: 0, diff: 330_000 });

  const removed = report({ ...input, oneOffUuids: [oneOff] });
  expect(removed.oneOffRemoved).toEqual([
    { uuid: oneOff, amount: 60_000, categoryName: "카페", lines: ["예산", "생활비"] },
  ]);
  expect(line(removed, "생활비")).toMatchObject({ spent: 20_000, over: 0, remaining: 20_000 });
});

test("전액 환급받은 지출만 있으면 0원으로 세고, 초과한 줄도 나누지 않고 사유를 남긴다", () => {
  const output = report({
    expenses: [expense(50_000, FOOD, { refund: 50_000 })],
    // 서버와 파일이 어긋나 초과했지만 나눌 실부담액이 없는 상태다.
    budget: budget({ spent: 10_000, limit: 5_000 }, { spent: 10_000, limit: 5_000 }, []),
  });
  expect(output.totalExpense).toBe(0);
  expect(output.categories).toEqual([
    { categoryUuid: FOOD.uuid, categoryName: "식비", amount: 0 },
  ]);
  expect(output.reductions).toEqual([
    {
      line: "living", uuid: null, name: "생활비", over: 5_000, base: 0, categories: [],
      reason: "나눌 카테고리 금액이 없습니다",
    },
  ]);
});

test("월말 리뷰는 초과한 줄의 예산 대상 실부담액이 0원이면 그 줄로 목표를 제안하지 않는다", () => {
  const output = report({
    expenses: [
      expense(150_000, HOUSE, { recurring: true }),
      expense(30_000, PHONE, { refund: 30_000 }),
    ],
    previous: { expenses: [expense(20_000, PHONE, { refund: 5_000 })] },
    budget: budget({ spent: 0, limit: 500_000 }, { spent: 0, limit: 400_000 }, [
      fixedItem(100_000, 150_000),
    ]),
    review: { runAt: RUN_AT, asOf: asOf(RUN_AT, "0.00") },
  });
  expect(shares(reduction(output, "고정비"))).toEqual([
    ["주거", 150_000, 50_000, 100_000],
    ["통신", 0, 0, 0],
  ]);
  expect(output.review.proposals).toEqual([]);
  expect(output.review.usual).toEqual([
    expect.objectContaining({ categoryUuid: PHONE.uuid, current: 0, previous: 15_000, aboveUsual: false }),
  ]);
  expect(output.review.asOf).toEqual({ current: "0.00", previous: 0, diff: "0.00" });
});

test("월말 리뷰의 평소 금액과 목표 제안은 실부담액으로 비교한다", () => {
  const input = (refund: number) => ({
    expenses: [expense(60_000, FOOD, { refund })],
    previous: { expenses: [expense(50_000, FOOD, { refund: 30_000 })] },
    review: { runAt: RUN_AT },
  });
  // 평소 20000 의 1.5배는 30000 이다.
  expect(report(input(30_000)).review.proposals).toEqual([]);
  expect(report(input(20_000)).review.proposals).toEqual([
    expect.objectContaining({ current: 40_000, previous: 20_000, ratio: "2.0", target: 20_000 }),
  ]);
});

test.each<[string, unknown]>([
  ["없음", undefined],
  ["음수", -1],
  ["결제 금액 초과", 1_001],
  ["소수", 0.5],
])("지출 행의 실부담액이 올바르지 않으면 실패한다: %s", (_, netAmount) => {
  const result = run({ expenses: [{ ...expense(1_000, FOOD), netAmount }], budget: null });
  expect(result.exitCode).not.toBe(0);
  expect(result.stderr).toContain("netAmount");
  expect(result.stdout).toBe("");
});

async function exported(records: Row[]) {
  const directory = mkdtempSync(join(tmpdir(), "accountbook-refund-export-"));
  directories.push(directory);
  const json = (data: unknown) => new Response(JSON.stringify({ data }));
  const tools = new AccountbookTools(
    new AccountbookClient(
      { apiBaseUrl: "https://accountbook.example.com/api/v1", apiToken: `fab_${"x".repeat(43)}` },
      async (input) =>
        String(input).endsWith("/categories")
          ? json([FOOD, CAFE].map(({ excluded, ...category }) => ({
              ...category, type: "EXPENSE", excludeFromBudget: excluded,
            })))
          : json({ items: records, totalPages: 1, totalElements: records.length, currentPage: 0 }),
    ),
    uuid(300),
    undefined,
    directory,
  );
  const response = await tools.call("list_expenses", {
    output: "file", startDate: SEPTEMBER.from, endDate: SEPTEMBER.to,
  });
  return JSON.parse(response.content[0].text) as { file: string; count: number };
}
const served = (id: number, category: Category, amounts: Row): Row => ({
  uuid: uuid(id), date: "2026-09-15T12:00:00", categoryUuid: category.uuid, userUuid: uuid(500),
  description: "예시 지출", excludeFromBudget: false, recurringExpenseUuid: null, ...amounts,
});
const servedWithRefund = [
  served(1, FOOD, { amount: 69_200, refundAmount: 49_200, refundedOn: "2026-10-05", netAmount: 20_000 }),
  served(2, FOOD, { amount: 8_000, refundAmount: 8_000, refundedOn: "2026-10-05", netAmount: 0 }),
  served(3, CAFE, { amount: 5_000, refundAmount: 0, refundedOn: null, netAmount: 5_000 }),
];

test("환급이 있는 달의 목록 파일로 낸 월 리포트 합계가 서버의 예산 합계와 같다", async () => {
  const { file, count } = await exported(servedWithRefund);
  const output = report({
    expenses: readFileSync(file, "utf8").trim().split("\n").map((row) => JSON.parse(row)),
    count,
    budget: budget({ spent: 25_000, limit: 100_000 }, { spent: 25_000, limit: 100_000 }, []),
  });
  expect(output.totalExpense).toBe(25_000);
  expect(output.checks.map((check: any) => [check.file, check.server, check.match])).toEqual([
    [25_000, 25_000, true],
    [25_000, 25_000, true],
  ]);
});

test("카테고리 합계 예시는 지출이면 실부담액을, 수입이면 금액을 더한다", async () => {
  const text = readFileSync(
    join(import.meta.dir, "../skills/accountbook-api/references/category-totals.md"),
    "utf8",
  );
  const [full, budgetBody] = [...text.matchAll(/```python\n([\s\S]*?)\n```/g)].map((match) => match[1]!);
  const originalBody = /        record = json\.loads\(line\)\n[\s\S]*?        count \+= 1\n/;
  expect(full).toMatch(originalBody);
  const totals = (script: string, file: string, count: number) => {
    const directory = mkdtempSync(join(tmpdir(), "accountbook-category-totals-"));
    directories.push(directory);
    const path = join(directory, "totals.py");
    writeFileSync(
      path,
      script
        .replace(/^result_file = .*$/m, `result_file = ${JSON.stringify(file)}`)
        .replace(/^expected_count = .*$/m, `expected_count = ${count}`),
    );
    const result = Bun.spawnSync(["python3", "-I", path], { cwd: directory });
    if (result.exitCode !== 0) throw new Error(result.stderr.toString());
    const output = JSON.parse(result.stdout.toString());
    return [
      output.count,
      output.totalAmount,
      output.categories.map((entry: any) => [entry.categoryName, entry.totalAmount]),
    ];
  };
  const { file, count } = await exported([
    ...servedWithRefund,
    { ...served(4, CAFE, { amount: 7_000, refundAmount: 1_000, refundedOn: "2026-10-05", netAmount: 6_000 }), excludeFromBudget: true },
  ]);
  expect(totals(full!, file, count)).toEqual([4, 31_000, [["식비", 20_000], ["카페", 11_000]]]);
  expect(totals(full!.replace(originalBody, () => `${budgetBody}\n`), file, count))
    .toEqual([4, 25_000, [["식비", 20_000], ["카페", 5_000]]]);

  const directory = mkdtempSync(join(tmpdir(), "accountbook-category-totals-"));
  directories.push(directory);
  const incomes = join(directory, "incomes.jsonl");
  writeFileSync(incomes, JSON.stringify(income(3_000)) + "\n");
  expect(totals(full!, incomes, 1)).toEqual([1, 3_000, [["급여", 3_000]]]);
});
