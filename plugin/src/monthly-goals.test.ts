import { expect, test } from "bun:test";
import { AccountbookClient, type FetchLike } from "./client.ts";
import { AccountbookTools } from "./tools.ts";

const uuid = (n: number) => `00000000-0000-4000-8000-${String(n).padStart(12, "0")}`;
const family = uuid(1);
const otherFamily = uuid(2);
const food = uuid(3);
const month = "2026-12";
const now = () => new Date("2026-11-30T15:00:00Z");
const path = `/api/v1/families/${family}/monthly-goals/${month}`;
const item = { categoryUuid: food, categoryName: "외식", amount: 10_000, reason: "평소 지출 기준" };
const goal = {
  month, version: 0, confirmedAt: null, confirmedByName: null, confirmedByMe: false, items: [],
};
const input = { familyUuid: family, month, expectedVersion: 0, confirmed: true, items: [item] };
const active = { uuid: food, name: "외식", type: "EXPENSE", excludeFromBudget: false };
const response = (data: unknown) => Response.json({ data });

function setup(fetcher: (url: URL, init: RequestInit) => Response | Promise<Response>, selected?: string) {
  const calls: { url: URL; init: RequestInit }[] = [];
  const fetcherStub: FetchLike = async (url, init = {}) => {
    const parsed = new URL(String(url));
    calls.push({ url: parsed, init });
    return fetcher(parsed, init);
  };
  const tools = new AccountbookTools(
    new AccountbookClient({ apiBaseUrl: "https://example.invalid/api/v1", apiToken: `fab_${"X".repeat(43)}` }, fetcherStub),
    selected, now,
  );
  return {
    calls,
    async call(name: string, args: unknown = {}) {
      const result = await tools.call(name, args);
      return JSON.parse(result.content[0].text);
    },
  };
}

test("월 목표 조회는 기본 가족을 사용하고 서버의 빈 목표를 보존한다", async () => {
  const { call, calls } = setup(() => response(goal), family);
  expect(await call("get_monthly_goals", { month })).toEqual(goal);
  expect(calls[0].url.pathname).toBe(path);
});

test("진행과 합계의 십진수는 JSON 숫자에서 손실 없이 읽는다", async () => {
  const progressItem = { ...item, goal: "10000", spent: "10000.01", remaining: "0", over: "0.01",
    percent: 101, over80: true, over100: true };
  const { call, calls } = setup((url) => {
    if (url.pathname.endsWith("/progress")) return response({ month, version: 1, items: [progressItem] });
    return new Response(`{"data":{"month":"${month}","at":"2026-12-31T20:00:00+09:00","total":9999999999999999.01,"tracked":true}}`);
  }, family);
  const { amount: _amount, reason: _reason, ...display } = progressItem;
  expect((await call("get_goal_progress", { month })).items).toEqual([display]);
  const at = "2026-12-31T20:00:00+09:00";
  expect(await call("get_budget_total_as_of", { month, at: `${at}[Asia/Seoul]` }))
    .toEqual({ month, at, total: "9999999999999999.01", tracked: true });
  expect(calls[1].url.searchParams.get("at")).toBe(at);
  expect(calls[1].url.search).toContain("%2B09%3A00");
});

test("시각을 생략하면 서버 시각을 쓰고 오프셋 없는 입력은 서버를 부르기 전에 거절한다", async () => {
  const untracked = { month, at: "2026-12-01T00:00:00Z", tracked: false, total: null };
  const { call, calls } = setup(() => response(untracked), family);
  expect(await call("get_budget_total_as_of")).toEqual(untracked);
  expect(calls[0].url.search).toBe("");
  expect((await call("get_budget_total_as_of", { at: "2026-12-01T00:00:00" })).error.code)
    .toBe("ACCOUNTBOOK_INVALID_INPUT");
  expect(calls).toHaveLength(1);
});

test("승인한 UUID와 이름을 다시 검사하고 PUT에는 서버가 받는 필드만 넣는다", async () => {
  const { call, calls } = setup((url, req) => {
    if (url.pathname.endsWith("/categories")) return response([active]);
    if (req.method === "PUT") return response({ ...goal, version: 1, items: [item] });
    return response(goal);
  });
  expect(await call("update_monthly_goals", input))
    .toEqual({ ...goal, version: 1, items: [{ ...item, amount: "10000" }] });
  expect(calls.map(({ url, init }) => [url.pathname, init.method]))
    .toEqual([[path, "GET"], [`/api/v1/families/${family}/categories`, "GET"], [path, "PUT"]]);
  expect(JSON.parse(String(calls[2].init.body))).toEqual({
    expectedVersion: 0, items: [{ categoryUuid: food, amount: item.amount, reason: item.reason }],
  });
});

test.each([
  [{ confirmed: false }, "ACCOUNTBOOK_INVALID_INPUT"],
  [{ familyUuid: undefined }, "ACCOUNTBOOK_INVALID_INPUT"],
  [{ month: "2026-11" }, "ACCOUNTBOOK_GOAL_MONTH_NOT_EDITABLE"],
  [{ month: "2027-02" }, "ACCOUNTBOOK_GOAL_MONTH_NOT_EDITABLE"],
  [{ items: [{ ...item, amount: 0.01 }] }, "ACCOUNTBOOK_INVALID_INPUT"],
  [{ items: [{ ...item, reason: "두\n줄" }] }, "ACCOUNTBOOK_INVALID_INPUT"],
  [{ items: [item, item] }, "ACCOUNTBOOK_INVALID_INPUT"],
] as const)("승인 입력 %j을 요청 전에 검증한다", async (override, code) => {
  const { call, calls } = setup(() => response(goal));
  expect((await call("update_monthly_goals", { ...input, ...override })).error.code).toBe(code);
  expect(calls).toEqual([]);
});

test.each([
  [[{ ...active, uuid: uuid(4) }], "ACCOUNTBOOK_GOAL_CATEGORY_CHANGED"],
  [[{ ...active, name: "새 이름" }], "ACCOUNTBOOK_GOAL_CATEGORY_CHANGED"],
  [[{ ...active, type: "INCOME" }], "ACCOUNTBOOK_GOAL_CATEGORY_CHANGED"],
  [[{ ...active, excludeFromBudget: true }], "ACCOUNTBOOK_GOAL_CATEGORY_EXCLUDED"],
] as const)("달라진 카테고리 %j는 승인 실행에서도 쓰지 않는다", async (categories, code) => {
  const { call, calls } = setup((url) => response(url.pathname.endsWith("/categories") ? categories : goal));
  expect((await call("update_monthly_goals", input)).error.code).toBe(code);
  expect(calls.every(({ init }) => init.method === "GET")).toBe(true);
});

test("삭제·예산 제외 이후에도 기존 UUID, 금액, 근거를 그대로 둔 항목은 보존한다", async () => {
  const deleted = { ...item, categoryUuid: uuid(4), categoryName: null, amount: 0 };
  const current = { ...goal, version: 1, items: [{ ...item, amount: "10000.00" }, deleted] };
  const { call, calls } = setup((url) => url.pathname.endsWith("/categories")
    ? response([{ ...active, excludeFromBudget: true }]) : response(current));
  await call("update_monthly_goals", { ...input, expectedVersion: 1, items: [item, deleted] });
  expect(calls.at(-1)?.init.method).toBe("PUT");
  expect((await call("update_monthly_goals", {
    ...input, expectedVersion: 1, items: [{ ...deleted, reason: "바뀐 근거" }],
  })).error.code).toBe("ACCOUNTBOOK_GOAL_CATEGORY_CHANGED");
});

test("항목 전체 교체는 빈 배열과 기존 목표를 합쳐 50개를 넘는 입력을 받는다", async () => {
  const categories = Array.from({ length: 51 }, (_, i) => ({ ...active, uuid: uuid(i + 20) }));
  const items = categories.map((cat) => ({ ...item, categoryUuid: cat.uuid }));
  const { call, calls } = setup((url) => response(url.pathname.endsWith("/categories") ? categories : goal));
  for (const list of [items, []]) {
    await call("update_monthly_goals", { ...input, items: list });
    const sent = calls.at(-1)?.init;
    expect(sent?.method).toBe("PUT");
    expect(JSON.parse(String(sent?.body)).items).toHaveLength(list.length);
  }
});

test("서버의 409는 허용한 현재 목표 필드만 전하고 쓰기를 다시 시도하지 않는다", async () => {
  const current = { ...goal, version: 2, items: [item] };
  const { call, calls } = setup((url, req) => {
    if (url.pathname.endsWith("/categories")) return response([active]);
    if (req.method === "PUT") return Response.json({
      code: "MG001", message: "원문", data: { ...current, items: [{ ...item, debug: "원문" }] },
    }, { status: 409 });
    return response(goal);
  });
  expect(await call("update_monthly_goals", input)).toEqual({
    error: { code: "ACCOUNTBOOK_GOAL_CHANGED", message: expect.any(String) },
    details: { current: { ...current, items: [{ ...item, amount: "10000" }] } },
  });
  expect(calls.filter(({ init }) => init.method === "PUT")).toHaveLength(1);
});

test("이미 달 버전이 달라졌으면 승인 실행에서 현재 값만 읽는다", async () => {
  const current = { ...goal, version: 1, items: [{ ...item, amount: "10000.00" }] };
  const { call, calls } = setup(() => response(current));
  expect(await call("update_monthly_goals", input)).toMatchObject({
    error: { code: "ACCOUNTBOOK_GOAL_CHANGED" }, details: { current },
  });
  expect(calls.map(({ init }) => init.method)).toEqual(["GET"]);
});

test.each([
  [409, { code: "MG001", data: { month: "2027-01" } }, "ACCOUNTBOOK_GOAL_CHANGED"],
  [400, { code: "MG002" }, "ACCOUNTBOOK_GOAL_MONTH_NOT_EDITABLE"],
  [400, { code: "MG003" }, "ACCOUNTBOOK_GOAL_CATEGORY_EXCLUDED"],
  [200, { data: { month } }, "ACCOUNTBOOK_OUTCOME_UNKNOWN"],
  [502, {}, "ACCOUNTBOOK_OUTCOME_UNKNOWN"],
] as const)("서버 응답 %d의 실패를 구분한다", async (status, payload, code) => {
  const { call } = setup((_, req) => req.method === "PUT"
    ? Response.json(payload, { status }) : response(goal));
  const result = await call("update_monthly_goals", { ...input, items: [] });
  expect(result.error.code).toBe(code);
  expect(result.details).toBeUndefined();
});

test("브리핑은 80% 초과 항목을 정렬해 200자가 넘어도 한 줄에 모두 담는다", async () => {
  const record = { categoryUuid: food, categoryName: "외식", goal: 10_000, spent: 8_100,
    remaining: 1900, over: 0, percent: 81, over80: true, over100: false };
  const many = Array.from({ length: 10 }, (_, i) => ({ ...record, categoryName: `예시${i}` }));
  const items = [
    ...many.reverse(),
    { ...record, categoryName: "초과\n카테고리", percent: 101, over100: true, over: 0.01 },
    { ...record, categoryName: "목표 없음", goal: 0, percent: null, over100: true, over: 1_001 },
    { ...record, categoryName: "경계값", percent: 80, over80: false },
    { ...record, categoryName: null },
  ];
  const { call, calls } = setup(() => response({ month, version: 1, items }), family);
  const result = await call("get_briefing_lines");
  expect(calls[0].url.pathname).toBe(`${path}/progress`);
  expect(result.lines).toEqual([[
    "목표 없음 목표 0원, 1,001원 넘음", "초과 카테고리 목표의 101%, 0.01원 넘음",
    ...many.reverse().map(({ categoryName }) => `${categoryName} 목표의 81%, 1,900원 남음`),
  ].join(" · ")]);
  expect(result.lines[0].length).toBeGreaterThan(200);
});

test("브리핑 줄이 비서의 플러그인당 2,000자 상한을 넘으면 앞 항목을 남기고 나머지 개수를 알린다", async () => {
  const record = { categoryUuid: food, goal: 10_000, spent: 8_100,
    remaining: 1900, over: 0, percent: 81, over80: true, over100: false };
  const part = (name: string) => `${name} 목표의 81%, 1,900원 남음`;
  const count = (text: string) => [...text].length;
  // 이모지는 UTF-16 두 칸이지만 비서는 코드 포인트로 센다.
  const names = Array.from({ length: 40 }, (_, i) => `😀${String(i).padStart(2, "0")}${"가".repeat(47)}`);
  // 경계: 27개 항목의 합이 정확히 2,000자면 줄임 없이 그대로 낸다.
  const exactNames = names.slice(0, 27);
  exactNames[26] += "나".repeat(2_000 - count(exactNames.map(part).join(" · ")));
  const exact = exactNames.map(part);
  const fits = exactNames.map((categoryName) => ({ ...record, categoryName }));
  const fitting = await setup(() => response({ month, version: 1, items: fits }), family).call("get_briefing_lines");
  expect(count(fitting.lines[0])).toBe(2_000);
  expect(fitting.lines).toEqual([exact.join(" · ")]);

  const over = names.map((categoryName) => ({ ...record, categoryName }));
  const result = await setup(() => response({ month, version: 1, items: over }), family).call("get_briefing_lines");
  expect(result.lines).toHaveLength(1);
  const [line] = result.lines;
  expect(count(line)).toBeLessThanOrEqual(2_000);
  const shown = line.split(" · ").slice(0, -1);
  expect(shown).toEqual(names.slice(0, shown.length).map(part));
  expect(line.endsWith(` · 외 ${names.length - shown.length}개 카테고리도 목표의 80%를 넘음`)).toBe(true);
  // UTF-16 길이(이모지 두 칸)로 셌다면 한 항목을 덜 남겨 아래 검사가 실패한다.
  const next = [...shown, part(names[shown.length]), `외 ${names.length - shown.length - 1}개 카테고리도 목표의 80%를 넘음`];
  expect(count(next.join(" · "))).toBeGreaterThan(2_000);
});

test("가족을 고를 수 없거나 초과 목표가 없으면 빈 목록을 반환한다", async () => {
  for (const families of [[], [{ uuid: family, name: "가족" }, { uuid: otherFamily, name: "다른 가족" }]]) {
    const { call, calls } = setup(() => response(families));
    expect(await call("get_briefing_lines")).toEqual({ lines: [] });
    expect(calls[0].url.pathname).toBe("/api/v1/families");
    expect(calls).toHaveLength(1);
  }
  expect(await setup(() => response({ month, version: 0, items: [] }), family)
    .call("get_briefing_lines")).toEqual({ lines: [] });
  const denied = setup(() => new Response(null, { status: 403 }), family);
  expect((await denied.call("get_briefing_lines")).error.code).toBe("ACCOUNTBOOK_FORBIDDEN");
});
