import { describe, expect, test } from "bun:test";
import { AccountbookClient } from "./client.ts";
import { AccountbookTools } from "./tools.ts";

const FAMILY = "11111111-1111-4111-8111-111111111111";
const CATEGORY = "22222222-2222-4222-8222-222222222222";
const INCOME_CATEGORY = "44444444-4444-4444-8444-444444444444";
const RECURRING = "55555555-5555-4555-8555-555555555555";
const EXPENSE = "77777777-7777-4777-8777-777777777777";
const TOKEN = `fab_${"x".repeat(43)}`;
const BASE = "https://accountbook.example.com/api/v1";
const json = (data: unknown, status = 200) => new Response(JSON.stringify({ data }), { status });
const result = (r: Awaited<ReturnType<AccountbookTools["call"]>>) => JSON.parse(r.content[0].text);

const template = {
  uuid: RECURRING,
  familyUuid: FAMILY,
  userUuid: "66666666-6666-4666-8666-666666666666",
  categoryUuid: CATEGORY,
  name: "예시 고정지출",
  amount: 1000,
  dayOfMonth: 5,
  status: "ACTIVE",
  generatedThisMonth: true,
};
// 일정 칸이 있는 백엔드의 응답. template 은 그 칸이 없던 백엔드의 응답이다.
const scheduled = {
  ...template,
  name: "예시 세금",
  dayOfMonth: 31,
  lastDay: true,
  payMonths: [6, 12],
  recordMode: "CONFIRM",
  dueDate: "2026-12-31",
  monthStatus: "PENDING",
  generatedThisMonth: false,
};
const pending = {
  recurringExpenseUuid: RECURRING,
  name: "예시 세금",
  amount: 1000,
  categoryUuid: CATEGORY,
  category: { uuid: CATEGORY, name: "예시 분류" },
  yearMonth: "2026-12",
  dueDate: "2026-12-31",
};

function setup(respond: (url: string, method: string) => Response | undefined = () => undefined) {
  const requests: Array<{ url: string; method: string; body: unknown }> = [];
  const tools = new AccountbookTools(
    new AccountbookClient({ apiBaseUrl: BASE, apiToken: TOKEN }, async (input, init) => {
      const url = String(input);
      const method = init?.method ?? "GET";
      requests.push({ url, method, body: init?.body ? JSON.parse(String(init.body)) : undefined });
      const custom = respond(url, method);
      if (custom) return custom;
      if (url.endsWith("/categories"))
        return json([
          { uuid: CATEGORY, name: "예시 분류", type: "EXPENSE", excludeFromBudget: false },
          { uuid: INCOME_CATEGORY, name: "수입 분류", type: "INCOME", excludeFromBudget: false },
        ]);
      if (method === "PUT") return json({ ...template, ...JSON.parse(String(init?.body)) });
      return json({ totalMonthlyAmount: 1000, items: [template] });
    }),
    FAMILY,
  );
  return { tools, requests };
}

describe("반복지출 도구", () => {
  test("목록은 반복지출 경로를 읽고 카테고리 이름을 붙이며 사용자 식별자를 내보내지 않는다", async () => {
    const { tools, requests } = setup();
    const response = result(await tools.call("list_recurring_expenses", { month: "2026-10" }));
    expect(requests.at(-1)?.url).toBe(`${BASE}/families/${FAMILY}/recurring-expenses?month=2026-10`);
    expect(response).toEqual({
      month: "2026-10",
      items: [
        {
          uuid: RECURRING,
          name: "예시 고정지출",
          amount: 1000,
          dayOfMonth: 5,
          lastDay: null,
          payMonths: null,
          recordMode: null,
          dueDate: null,
          monthStatus: null,
          categoryUuid: CATEGORY,
          categoryName: "예시 분류",
          generatedThisMonth: true,
        },
      ],
      pendingConfirmations: [],
    });
    expect(JSON.stringify(response)).not.toContain("userUuid");
  });

  test("목록은 납부하는 달과 날짜, 기록 방식, 조회한 달의 상태와 확인 대기를 내보낸다", async () => {
    const { tools } = setup((url) =>
      url.includes("/recurring-expenses")
        ? json({ totalMonthlyAmount: 1000, items: [scheduled], pendingConfirmations: [pending] })
        : undefined,
    );
    const response = result(await tools.call("list_recurring_expenses", { month: "2026-12" }));
    expect(response).toEqual({
      month: "2026-12",
      items: [
        {
          uuid: RECURRING,
          name: "예시 세금",
          amount: 1000,
          dayOfMonth: 31,
          lastDay: true,
          payMonths: [6, 12],
          recordMode: "CONFIRM",
          dueDate: "2026-12-31",
          monthStatus: "PENDING",
          categoryUuid: CATEGORY,
          categoryName: "예시 분류",
          generatedThisMonth: false,
        },
      ],
      pendingConfirmations: [
        {
          recurringExpenseUuid: RECURRING,
          name: "예시 세금",
          amount: 1000,
          categoryUuid: CATEGORY,
          categoryName: "예시 분류",
          yearMonth: "2026-12",
          dueDate: "2026-12-31",
        },
      ],
    });
  });

  test("내지 않는 달의 예정일이 없어도 목록을 읽는다", async () => {
    const item = { ...scheduled, dueDate: null, monthStatus: "NOT_DUE" };
    const { tools } = setup((url) =>
      url.includes("/recurring-expenses") ? json({ items: [item], pendingConfirmations: [] }) : undefined,
    );
    const response = result(await tools.call("list_recurring_expenses", { month: "2026-07" }));
    expect(response.items[0]).toMatchObject({ dueDate: null, monthStatus: "NOT_DUE" });
  });

  test("되돌린 백엔드가 납부일 0을 주어도 목록 전체를 읽는다", async () => {
    const { tools } = setup((url) =>
      url.includes("/recurring-expenses") ? json({ items: [template, { ...template, dayOfMonth: 0 }] }) : undefined,
    );
    const response = result(await tools.call("list_recurring_expenses", {}));
    expect(response.items.map((item: { dayOfMonth: number }) => item.dayOfMonth)).toEqual([5, 0]);
    expect(response.items[1].recordMode).toBeNull();
  });

  test("월을 생략하면 query 없이 이번 달을 읽고, 잘못된 월은 호출하지 않는다", async () => {
    const { tools, requests } = setup();
    await tools.call("list_recurring_expenses", {});
    expect(requests.at(-1)?.url).toEndWith("/recurring-expenses");
    requests.length = 0;
    for (const month of ["2026-13", "2026-1", "2026-10-01"])
      expect(
        result(await tools.call("list_recurring_expenses", { month })).error.code,
      ).toBe("ACCOUNTBOOK_INVALID_INPUT");
    expect(requests).toHaveLength(0);
  });

  test("수정은 바꾼 칸만 PUT 하고 카테고리 이름을 지출 카테고리 UUID로 바꾼다", async () => {
    const { tools, requests } = setup();
    const response = result(
      await tools.call("update_recurring_expense", {
        recurringExpenseUuid: RECURRING,
        name: "새 이름",
        amount: 2000,
        categoryName: "예시 분류",
        confirmed: true,
      }),
    );
    expect(requests.at(-1)?.method).toBe("PUT");
    expect(requests.at(-1)?.url).toBe(`${BASE}/families/${FAMILY}/recurring-expenses/${RECURRING}`);
    expect(requests.at(-1)?.body).toEqual({ name: "새 이름", amount: 2000, categoryUuid: CATEGORY });
    expect(response).toMatchObject({ uuid: RECURRING, name: "새 이름", amount: 2000 });
    expect(requests.filter((request) => request.url.endsWith("/categories"))).toHaveLength(1);
  });

  test("수정은 납부하는 달과 날짜, 말일, 기록 방식을 그대로 보내고 바뀐 설정을 돌려준다", async () => {
    for (const change of [
      { dayOfMonth: 31, payMonths: [6, 12] },
      { lastDay: true, recordMode: "CONFIRM" },
      { lastDay: false, dayOfMonth: 15 },
      { payMonths: [1] },
    ]) {
      const { tools, requests } = setup((_url, method) =>
        method === "PUT" ? json({ ...scheduled, ...change }) : undefined,
      );
      const response = result(
        await tools.call("update_recurring_expense", {
          recurringExpenseUuid: RECURRING,
          ...change,
          confirmed: true,
        }),
      );
      expect(requests.at(-1)?.body).toEqual(change);
      expect(response).toMatchObject(change);
    }
  });

  const update = { recurringExpenseUuid: RECURRING, amount: 2000, confirmed: true };

  test("PUT 의 2xx 응답을 해석할 수 없으면 결과 불명으로 답한다", async () => {
    const bodies: Array<() => Response> = [
      () => json({}),
      () => json(null),
      () => new Response(JSON.stringify({}), { status: 200 }),
      () => json({ uuid: RECURRING }),
      () => new Response(null, { status: 204 }),
      () => new Response("not json", { status: 200 }),
    ];
    for (const respond of bodies) {
      const { tools, requests } = setup((_url, method) => (method === "PUT" ? respond() : undefined));
      expect(result(await tools.call("update_recurring_expense", update)).error.code).toBe(
        "ACCOUNTBOOK_OUTCOME_UNKNOWN",
      );
      expect(requests.filter((request) => request.method === "PUT")).toHaveLength(1);
    }
  });

  test("PUT 의 5xx 는 결과 불명, 확정 거절은 해당 오류를 유지한다", async () => {
    const expected: Array<[number, string]> = [
      [500, "ACCOUNTBOOK_OUTCOME_UNKNOWN"],
      [503, "ACCOUNTBOOK_OUTCOME_UNKNOWN"],
      [401, "ACCOUNTBOOK_UNAUTHORIZED"],
      [403, "ACCOUNTBOOK_FORBIDDEN"],
      [404, "ACCOUNTBOOK_NOT_FOUND"],
      [422, "ACCOUNTBOOK_BAD_REQUEST"],
    ];
    for (const [status, code] of expected) {
      const { tools } = setup((_url, method) =>
        method === "PUT" ? new Response("{}", { status }) : undefined,
      );
      expect(result(await tools.call("update_recurring_expense", update)).error.code).toBe(code);
    }
  });

  test("PUT 전에 카테고리 조회가 실패하면 PUT 을 보내지 않고 조회 오류를 유지한다", async () => {
    const { tools, requests } = setup((url) =>
      url.endsWith("/categories") ? new Response("{}", { status: 503 }) : undefined,
    );
    expect(result(await tools.call("update_recurring_expense", update)).error.code).toBe(
      "ACCOUNTBOOK_UNAVAILABLE",
    );
    expect(requests.every((request) => request.method === "GET")).toBe(true);
  });

  test("목록 응답 구조가 잘못되면 INVALID_RESPONSE 를 유지한다", async () => {
    const { tools } = setup((url, method) =>
      method === "GET" && url.includes("/recurring-expenses") ? json({}) : undefined,
    );
    expect(result(await tools.call("list_recurring_expenses", {})).error.code).toBe(
      "ACCOUNTBOOK_INVALID_RESPONSE",
    );
  });

  test("수입 카테고리는 반복지출에 쓰지 않는다", async () => {
    const { tools, requests } = setup();
    const response = result(
      await tools.call("update_recurring_expense", {
        recurringExpenseUuid: RECURRING,
        categoryUuid: INCOME_CATEGORY,
        confirmed: true,
      }),
    );
    expect(response.error.code).toBe("ACCOUNTBOOK_CATEGORY_SELECTION");
    expect(requests.every((request) => request.method === "GET")).toBe(true);
  });

  test("확인이나 바꿀 칸이 없거나 일정이 잘못되면 호출하지 않는다", async () => {
    const { tools, requests } = setup();
    for (const args of [
      { recurringExpenseUuid: RECURRING, amount: 2000 },
      { recurringExpenseUuid: RECURRING, confirmed: true },
      { recurringExpenseUuid: RECURRING, dayOfMonth: 0, confirmed: true },
      { recurringExpenseUuid: RECURRING, dayOfMonth: 32, confirmed: true },
      { recurringExpenseUuid: RECURRING, dayOfMonth: 31, lastDay: true, confirmed: true },
      { recurringExpenseUuid: RECURRING, payMonths: [], confirmed: true },
      { recurringExpenseUuid: RECURRING, payMonths: [6, 6], confirmed: true },
      { recurringExpenseUuid: RECURRING, payMonths: [0], confirmed: true },
      { recurringExpenseUuid: RECURRING, payMonths: [13], confirmed: true },
      { recurringExpenseUuid: RECURRING, recordMode: "MANUAL", confirmed: true },
      { recurringExpenseUuid: RECURRING, name: " ", confirmed: true },
      { recurringExpenseUuid: "../x", amount: 2000, confirmed: true },
    ])
      expect(result(await tools.call("update_recurring_expense", args)).error.code).toBe(
        "ACCOUNTBOOK_INVALID_INPUT",
      );
    expect(requests).toHaveLength(0);
  });

  test("연동 토큰이 반복지출 경로를 허용받지 못하면 권한 오류로 답한다", async () => {
    const { tools } = setup((url) =>
      url.includes("/recurring-expenses") ? new Response("{}", { status: 403 }) : undefined,
    );
    expect(result(await tools.call("list_recurring_expenses", {})).error.code).toBe(
      "ACCOUNTBOOK_FORBIDDEN",
    );
  });
});

describe("고정비 확인 도구", () => {
  const confirm = {
    recurringExpenseUuid: RECURRING,
    yearMonth: "2027-01",
    amount: 155610,
    confirmed: true,
  };
  const recorded = {
    uuid: EXPENSE,
    categoryUuid: CATEGORY,
    amount: 155610,
    refundAmount: 0,
    refundedOn: null,
    netAmount: 155610,
    description: "예시 세금",
    date: "2027-01-03T00:00:00",
    recurringExpenseUuid: RECURRING,
  };
  const target = `${BASE}/families/${FAMILY}/recurring-expenses/${RECURRING}/confirm`;
  const failing = (status: number, body: unknown) =>
    setup(() => new Response(JSON.stringify(body), { status }));

  test("확인하면 예정한 달과 실제 금액을 확인 경로로 한 번 보내고 고정지출 기록을 돌려준다", async () => {
    const { tools, requests } = setup(() => json(recorded, 201));
    const response = result(await tools.call("confirm_recurring_expense", confirm));
    expect(requests).toEqual([
      { url: target, method: "POST", body: { yearMonth: "2027-01", amount: 155610 } },
    ]);
    expect(response).toMatchObject({ uuid: EXPENSE, amount: 155610, recurringExpenseUuid: RECURRING });
  });

  test("예정한 달보다 먼저 낸 날짜도 예정한 달과 함께 그대로 보낸다", async () => {
    const { tools, requests } = setup(() => json({ ...recorded, date: "2026-12-27T00:00:00" }, 201));
    const response = result(
      await tools.call("confirm_recurring_expense", { ...confirm, date: "2026-12-27" }),
    );
    expect(requests[0]?.body).toEqual({ yearMonth: "2027-01", amount: 155610, date: "2026-12-27" });
    expect(response.date).toBe("2026-12-27T00:00:00");
  });

  test("확인, 예정한 달, 금액이 없거나 형식이 틀리면 호출하지 않는다", async () => {
    const { tools, requests } = setup();
    for (const change of [
      { confirmed: undefined },
      { confirmed: false },
      { yearMonth: undefined },
      { yearMonth: "2027-13" },
      { yearMonth: "2027-01-03" },
      { amount: undefined },
      { amount: 0 },
      { amount: 0.001 },
      { date: "2027-02-30" },
      { date: "2027-01-03T00:00:00" },
      { recurringExpenseUuid: "../x" },
      { categoryName: "예시 분류" },
    ])
      expect(
        result(await tools.call("confirm_recurring_expense", { ...confirm, ...change })).error.code,
      ).toBe("ACCOUNTBOOK_INVALID_INPUT");
    expect(requests).toHaveLength(0);
  });

  test("이미 기록한 달과 지금 확인할 수 없는 달은 같은 오류 코드로 이유를 알린다", async () => {
    for (const [status, code, message] of [
      [409, "RE003", "이미 기록한 달"],
      [400, "RE004", "지금 확인할 수 없는 달"],
    ] as const) {
      const { tools, requests } = failing(status, { code, message: "서버 원문" });
      const { error } = result(await tools.call("confirm_recurring_expense", confirm));
      expect(error.code).toBe("ACCOUNTBOOK_BAD_REQUEST");
      expect(error.message).toContain(message);
      expect(error.message).not.toContain("서버 원문");
      expect(requests).toHaveLength(1);
    }
  });

  test("다른 거절과 서버 오류는 공통 오류를 따르고, 읽을 수 없는 성공은 결과 불명이다", async () => {
    for (const [status, body, code] of [
      [400, { code: "E003" }, "ACCOUNTBOOK_BAD_REQUEST"],
      [404, { code: "RE001" }, "ACCOUNTBOOK_NOT_FOUND"],
      [403, {}, "ACCOUNTBOOK_FORBIDDEN"],
      [503, {}, "ACCOUNTBOOK_OUTCOME_UNKNOWN"],
      [201, {}, "ACCOUNTBOOK_OUTCOME_UNKNOWN"],
    ] as const) {
      const { tools, requests } = failing(status, body);
      const { error } = result(await tools.call("confirm_recurring_expense", confirm));
      expect(error.code).toBe(code);
      expect(error.message).not.toContain("확인할 수 없는 달");
      expect(requests).toHaveLength(1);
    }
  });
});

describe("반복 수입 도구", () => {
  const collection = `${BASE}/families/${FAMILY}/recurring-incomes`;
  const income = {
    uuid: RECURRING,
    userUuid: template.userUuid,
    name: "예시 월급",
    amount: "1000.25",
    schedule: { kind: "LAST_DAY", dayOfMonth: null },
    categoryUuid: INCOME_CATEGORY,
    category: { name: "예시 분류", type: "INCOME" },
    processedForMonth: true,
  };
  const update = { recurringIncomeUuid: RECURRING, confirmed: true };

  test("목록은 지정 월의 처리 여부와 일정을 반환하며 월을 생략하면 서버 기본값을 쓴다", async () => {
    const dated = { ...income, schedule: { kind: "DAY_OF_MONTH", dayOfMonth: 31 } };
    const { tools, requests } = setup(() => json({ items: [income, dated] }));
    const response = result(await tools.call("list_recurring_incomes", { month: "2026-10" }));
    expect(requests).toEqual([{ url: `${collection}?month=2026-10`, method: "GET", body: undefined }]);
    const first = {
      uuid: RECURRING,
      name: income.name,
      amount: income.amount,
      schedule: income.schedule,
      categoryUuid: INCOME_CATEGORY,
      categoryName: "예시 분류",
      processedForMonth: true,
    };
    expect(response).toEqual({
      month: "2026-10",
      items: [first, { ...first, schedule: dated.schedule }],
    });
    expect(result(await tools.call("list_recurring_incomes", {})).month).toBeNull();
    expect(requests.at(-1)?.url).toBe(collection);
  });

  test("지출과 수입 카테고리 이름이 같아도 가족의 수입 UUID로 바꾸고 수정 필드만 보낸다", async () => {
    const categories = [
      { uuid: CATEGORY, name: "예시 분류", type: "EXPENSE", excludeFromBudget: false },
      { uuid: INCOME_CATEGORY, name: "예시 분류", type: "INCOME", excludeFromBudget: false },
    ];
    const { tools, requests } = setup((url) =>
      url.endsWith("/categories") ? json(categories) : json({ ...income, amount: 2000.25 }),
    );
    const schedule = { kind: "LAST_DAY" };
    const response = result(
      await tools.call("update_recurring_income", {
        ...update,
        amount: 2000.25,
        schedule,
        categoryName: "예시 분류",
      }),
    );
    expect(requests.map((request) => request.url)).toEqual([
      `${BASE}/families/${FAMILY}/categories`,
      `${collection}/${RECURRING}`,
    ]);
    expect(requests.at(-1)?.method).toBe("PUT");
    expect(requests.at(-1)?.body).toEqual({ amount: 2000.25, schedule, categoryUuid: INCOME_CATEGORY });
    expect(response).toMatchObject({ amount: 2000.25, categoryName: "예시 분류" });
  });

  test("확인과 수정 필드가 필요하며 잘못된 일정이나 지출 카테고리는 쓰지 않는다", async () => {
    const { tools, requests } = setup();
    for (const invalid of [
      { ...update, amount: 2000, confirmed: undefined },
      { ...update, amount: 2000, confirmed: false },
      update,
      { ...update, schedule: { kind: "DAY_OF_MONTH", dayOfMonth: 32 } },
      { ...update, schedule: { kind: "DAY_OF_MONTH" } },
      { ...update, schedule: { kind: "LAST_DAY", dayOfMonth: 31 } },
    ]) {
      expect(result(await tools.call("update_recurring_income", invalid)).error.code).toBe(
        "ACCOUNTBOOK_INVALID_INPUT",
      );
    }
    expect(requests).toHaveLength(0);
    const response = result(
      await tools.call("update_recurring_income", { ...update, categoryUuid: CATEGORY }),
    );
    expect(response.error.code).toBe("ACCOUNTBOOK_CATEGORY_SELECTION");
    expect(requests.map((request) => request.method)).toEqual(["GET"]);
  });

  test("카테고리 변경 없는 부분 수정은 직접 PUT 하고 응답 검증 실패는 결과 불명으로 답한다", async () => {
    const { tools, requests } = setup(() => json({}));
    const schedule = { kind: "DAY_OF_MONTH", dayOfMonth: 31 };
    const response = result(await tools.call("update_recurring_income", { ...update, schedule }));
    expect(response.error.code).toBe("ACCOUNTBOOK_OUTCOME_UNKNOWN");
    expect(requests).toEqual([
      { url: `${collection}/${RECURRING}`, method: "PUT", body: { schedule } },
    ]);
  });
});
