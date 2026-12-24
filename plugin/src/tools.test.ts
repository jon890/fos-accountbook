import { describe, expect, test } from "bun:test";
import { AccountbookClient } from "./client.ts";
import { AccountbookTools } from "./tools.ts";

const FAMILY = "11111111-1111-4111-8111-111111111111";
const CATEGORY = "22222222-2222-4222-8222-222222222222";
const INCOME_CATEGORY = "44444444-4444-4444-8444-444444444444";
const RECORD = "33333333-3333-4333-8333-333333333333";
const TOKEN = `fab_${"x".repeat(43)}`;
const BASE = "https://accountbook.example.com/api/v1";
const json = (data: unknown, status = 200) => new Response(JSON.stringify({ data }), { status });
const result = (r: Awaited<ReturnType<AccountbookTools["call"]>>) => JSON.parse(r.content[0].text);

function setup(families = [{ uuid: FAMILY, name: "예시 가족" }], defaultFamily?: string) {
  const requests: Array<{
    url: string;
    method: string;
    body: Record<string, unknown> | undefined;
  }> = [];
  const tools = new AccountbookTools(
    new AccountbookClient({ apiBaseUrl: BASE, apiToken: TOKEN }, async (input, init) => {
      expect(new Headers(init?.headers).get("Authorization")).toBe(`Bearer ${TOKEN}`);
      expect(init?.redirect).toBe("error");
      const url = String(input);
      const method = init?.method ?? "GET";
      const body = init?.body ? JSON.parse(String(init.body)) : undefined;
      requests.push({ url, method, body });
      if (url.endsWith("/families")) return json(families);
      if (url.endsWith("/categories"))
        return json([
          { uuid: CATEGORY, name: "예시 분류", type: "EXPENSE", excludeFromBudget: false },
          { uuid: INCOME_CATEGORY, name: "예시 분류", type: "INCOME", excludeFromBudget: false },
          { uuid: RECORD, name: "수입 전용", type: "INCOME", excludeFromBudget: false },
          { uuid: FAMILY, name: "지출 전용", type: "EXPENSE", excludeFromBudget: false },
        ]);
      if (method === "DELETE") return json(null);
      if (url.includes("?"))
        return json({ items: [], totalPages: 0, currentPage: 0, totalElements: 0 });
      return json({
        uuid: RECORD,
        amount: 100,
        date: "2026-09-30T12:00:00",
        description: "예시 기록",
        categoryUuid: url.includes("/incomes/") ? INCOME_CATEGORY : CATEGORY,
        recurringExpenseUuid: null,
        ...body,
      });
    }),
    defaultFamily,
  );
  return { tools, requests };
}

describe("지출 환급액", () => {
  const record = {
    uuid: RECORD,
    amount: 69200,
    date: "2026-11-10T12:00:00",
    description: "예시 진료",
    categoryUuid: CATEGORY,
    recurringExpenseUuid: null,
  };
  const refunded = {
    ...record,
    refundAmount: 49200,
    refundedOn: "2026-12-05",
    netAmount: 20000,
    paymentMethodUuid: null,
    paymentMethodName: null,
  };
  const answering = (respond: () => Response) => {
    const bodies: unknown[] = [];
    const tools = new AccountbookTools(
      new AccountbookClient({ apiBaseUrl: BASE, apiToken: TOKEN }, async (_input, init) => {
        if (init?.body) bodies.push(JSON.parse(String(init.body)));
        return respond();
      }),
      FAMILY,
    );
    return { tools, bodies };
  };
  const update = { transactionUuid: RECORD, confirmed: true };
  const create = { amount: 69200, date: record.date, categoryName: "예시 분류" };

  test("등록할 때 환급액과 날짜를 함께 적으면 그대로 보낸다", async () => {
    const { tools, requests } = setup(undefined, FAMILY);
    const response = await tools.call("create_expense", {
      ...create,
      refundAmount: 49200,
      refundedOn: "2026-12-05",
    });
    expect(response).not.toHaveProperty("isError");
    expect(requests.at(-1)?.method).toBe("POST");
    expect(requests.at(-1)?.body).toEqual({
      amount: 69200,
      date: record.date,
      categoryUuid: CATEGORY,
      refundAmount: 49200,
      refundedOn: "2026-12-05",
    });
  });

  test("수정은 환급액과 날짜 가운데 하나만 보내도 그 칸만 보낸다", async () => {
    for (const change of [
      { refundAmount: 49200 },
      { refundedOn: "2026-12-05" },
      { refundAmount: 0 },
      { refundAmount: 49200, refundedOn: "2026-12-05" },
    ]) {
      const { tools, bodies } = answering(() => json(refunded));
      const response = await tools.call("update_expense", { ...update, ...change });
      expect(bodies).toEqual([change]);
      expect(result(response)).toEqual(refunded);
    }
  });

  test("음수나 소수 환급액, 날짜가 아닌 값, 수입의 환급은 요청 없이 거절한다", async () => {
    const { tools, requests } = setup(undefined, FAMILY);
    for (const [name, args] of [
      ["update_expense", { ...update, refundAmount: -1 }],
      ["update_expense", { ...update, refundAmount: 0.5 }],
      ["update_expense", { ...update, refundAmount: 10_000_000_000 }],
      ["update_expense", { ...update, refundedOn: "2026-02-30" }],
      ["update_expense", { ...update, refundedOn: "2026-12-05T12:00:00" }],
      ["update_expense", update],
      ["create_expense", { ...create, refundAmount: -1 }],
      ["create_income", { ...create, refundAmount: 100 }],
      ["update_income", { ...update, refundAmount: 100 }],
    ] as const)
      expect(result(await tools.call(name, args)).error.code).toBe("ACCOUNTBOOK_INVALID_INPUT");
    expect(requests).toHaveLength(0);
  });

  test("환급액이 결제 금액보다 크다는 400 은 이유를 알리고 다른 400 은 같은 안내를 유지한다", async () => {
    const refusal = (code: string) =>
      new Response(JSON.stringify({ success: false, status: 400, code, message: TOKEN }), {
        status: 400,
      });
    for (const change of [{ refundAmount: 70000 }, { amount: 40000 }]) {
      const { tools } = answering(() => refusal("E005"));
      expect(result(await tools.call("update_expense", { ...update, ...change })).error).toEqual({
        code: "ACCOUNTBOOK_BAD_REQUEST",
        message: "환급액은 결제 금액보다 클 수 없습니다",
      });
    }
    for (const response of [refusal("E003"), new Response("not json", { status: 400 })]) {
      const { tools } = answering(() => response);
      expect(
        result(await tools.call("update_expense", { ...update, refundAmount: 1 })).error,
      ).toEqual({ code: "ACCOUNTBOOK_BAD_REQUEST", message: "요청 값을 확인해 주세요." });
    }
  });

  test("목록과 단건 조회는 결제 금액, 환급액, 환급받은 날짜, 실부담액을 돌려준다", async () => {
    const page = { items: [refunded], totalPages: 1, totalElements: 1, currentPage: 0 };
    expect(
      result(await answering(() => json(refunded)).tools.call("get_expense", { transactionUuid: RECORD })),
    ).toEqual(refunded);
    expect(result(await answering(() => json(page)).tools.call("list_expenses", {}))).toEqual(page);
  });

  test("환급과 결제수단 필드가 없는 서버 응답은 둘 다 없는 지출로 채우고 수입에는 넣지 않는다", async () => {
    const filled = {
      ...record,
      refundAmount: 0,
      refundedOn: null,
      netAmount: 69200,
      paymentMethodUuid: null,
      paymentMethodName: null,
    };
    const page = { items: [record], totalPages: 1, totalElements: 1, currentPage: 0 };
    const one = { transactionUuid: RECORD };
    const single = () => answering(() => json(record)).tools;
    const list = () => answering(() => json(page)).tools;
    expect(result(await single().call("get_expense", one))).toEqual(filled);
    expect(result(await list().call("list_expenses", {})).items).toEqual([filled]);
    expect(
      result(await single().call("update_expense", { ...update, description: "예시" })),
    ).toEqual(filled);
    expect(result(await single().call("get_income", one))).toEqual(record);
    expect(result(await list().call("list_incomes", {})).items).toEqual([record]);
  });
});

describe("지출의 결제수단", () => {
  const CARD = "66666666-6666-4666-8666-666666666661";
  const create = { amount: 5000, date: "2026-12-25T12:00:00", categoryName: "예시 분류" };
  const update = { transactionUuid: RECORD, confirmed: true };

  // 이름이 같은 결제수단은 하나만 두는 가계부 서버 대역이다.
  function ledger(names: string[] = [], fail: { paymentMethod?: number; expense?: number } = {}) {
    const methods = names.map((name, index) => ({
      uuid: `66666666-6666-4666-8666-66666666666${index + 1}`,
      name,
    }));
    const requests: Array<{ url: URL; method: string; body?: Record<string, unknown> }> = [];
    const tools = new AccountbookTools(
      new AccountbookClient({ apiBaseUrl: BASE, apiToken: TOKEN }, async (input, init) => {
        const url = new URL(String(input));
        const method = init?.method ?? "GET";
        const body = init?.body ? JSON.parse(String(init.body)) : undefined;
        requests.push({ url, method, body });
        if (url.pathname.endsWith("/categories"))
          return json([
            { uuid: CATEGORY, name: "예시 분류", type: "EXPENSE", excludeFromBudget: false },
          ]);
        if (url.pathname.endsWith("/payment-methods")) {
          if (method === "GET") return json(methods);
          if (fail.paymentMethod) return new Response("{}", { status: fail.paymentMethod });
          const found = methods.find((item) => item.name === body.name);
          if (found) return json({ ...found, created: false });
          const item = {
            uuid: `66666666-6666-4666-8666-66666666666${methods.length + 1}`,
            name: body.name,
          };
          methods.push(item);
          return json({ ...item, created: true }, 201);
        }
        if (method === "GET")
          return json({ items: [], totalPages: 0, currentPage: 0, totalElements: 0 });
        if (fail.expense) return new Response("{}", { status: fail.expense });
        return json({
          uuid: RECORD,
          description: null,
          amount: 5000,
          date: create.date,
          ...body,
          paymentMethodName:
            methods.find((item) => item.uuid === body.paymentMethodUuid)?.name ?? null,
        });
      }),
      FAMILY,
    );
    const writes = () =>
      requests
        .filter((item) => item.method !== "GET")
        .map((item) => [item.method, item.url.pathname.split("/").slice(5).join("/"), item.body]);
    return { tools, methods, requests, writes };
  }

  test("결제수단 목록 도구는 가족의 uuid 와 이름만 돌려준다", async () => {
    const requests: string[] = [];
    const tools = new AccountbookTools(
      new AccountbookClient({ apiBaseUrl: BASE, apiToken: TOKEN }, async (input) => {
        requests.push(String(input));
        return json([{ uuid: CARD, name: "생활비 카드", createdAt: "2026-12-25T12:00:00" }]);
      }),
      FAMILY,
    );
    expect(result(await tools.call("list_payment_methods", {}))).toEqual([
      { uuid: CARD, name: "생활비 카드" },
    ]);
    expect(requests).toEqual([`${BASE}/families/${FAMILY}/payment-methods`]);
  });

  test("처음 쓰는 이름은 결제수단을 만들었다고 알리고 두 번째에는 같은 것을 쓴다", async () => {
    const { tools, methods, writes } = ledger();
    const args = { ...create, paymentMethodName: " 생활비  카드 " };
    const first = result(await tools.call("create_expense", args));
    expect(first).toMatchObject({
      paymentMethodUuid: CARD,
      paymentMethodName: "생활비 카드",
      paymentMethodCreated: true,
    });
    const second = result(await tools.call("create_expense", args));
    expect(second.paymentMethodUuid).toBe(CARD);
    expect(second).not.toHaveProperty("paymentMethodCreated");
    expect(methods).toHaveLength(1);
    const expense = {
      amount: 5000,
      date: create.date,
      categoryUuid: CATEGORY,
      paymentMethodUuid: CARD,
    };
    expect(writes().slice(0, 2)).toEqual([
      ["POST", "payment-methods", { name: "생활비 카드" }],
      ["POST", "expenses", expense],
    ]);
  });

  test("수정은 결제수단만 바꾸거나 비울 수 있다", async () => {
    const { tools, writes } = ledger(["생활비 카드"]);
    const changed = await tools.call("update_expense", {
      ...update,
      paymentMethodName: "생활비 카드",
    });
    expect(result(changed).paymentMethodName).toBe("생활비 카드");
    await tools.call("update_expense", { ...update, clearPaymentMethod: true });
    expect(writes()).toEqual([
      ["POST", "payment-methods", { name: "생활비 카드" }],
      ["PUT", `expenses/${RECORD}`, { paymentMethodUuid: CARD }],
      ["PUT", `expenses/${RECORD}`, { clearPaymentMethod: true }],
    ]);
  });

  test("비었거나 50자를 넘는 이름, 고르면서 비우는 수정, 수입의 결제수단은 요청 없이 거절한다", async () => {
    const { tools, requests } = ledger();
    const paymentMethodName = "생활비 카드";
    for (const [name, args] of [
      ["create_expense", { ...create, paymentMethodName: "  " }],
      ["create_expense", { ...create, paymentMethodName: "가".repeat(51) }],
      ["create_expense", { ...create, clearPaymentMethod: true }],
      ["update_expense", { ...update, paymentMethodName, clearPaymentMethod: true }],
      ["update_expense", { ...update, clearPaymentMethod: false }],
      ["list_expenses", { paymentMethodName: "" }],
      ["create_income", { ...create, paymentMethodName }],
      ["update_income", { ...update, paymentMethodName }],
      ["update_income", { ...update, clearPaymentMethod: true }],
      ["list_incomes", { paymentMethodName }],
    ] as const)
      expect(result(await tools.call(name, args)).error.code).toBe("ACCOUNTBOOK_INVALID_INPUT");
    expect(requests).toHaveLength(0);
  });

  test("카테고리를 고르지 못하면 결제수단도 만들지 않는다", async () => {
    const { tools, writes } = ledger();
    const response = await tools.call("create_expense", {
      ...create,
      categoryName: "없는 분류",
      paymentMethodName: "생활비 카드",
    });
    expect(result(response).error.code).toBe("ACCOUNTBOOK_CATEGORY_SELECTION");
    expect(writes()).toEqual([]);
  });

  test("결제수단 추가가 실패하면 지출을 보내지 않고 다시 시도할 수 있는 오류로 알린다", async () => {
    const { tools, writes } = ledger([], { paymentMethod: 503 });
    const response = await tools.call("create_expense", {
      ...create,
      paymentMethodName: "생활비 카드",
    });
    expect(result(response)).toEqual({
      error: { code: "ACCOUNTBOOK_UNAVAILABLE", message: expect.any(String) },
    });
    expect(writes().map(([, path]) => path)).toEqual(["payment-methods"]);
  });

  test("결제수단을 만든 뒤 지출이 실패하면 오류 옆에 만든 사실을 알린다", async () => {
    for (const [status, code] of [
      [400, "ACCOUNTBOOK_BAD_REQUEST"],
      [503, "ACCOUNTBOOK_OUTCOME_UNKNOWN"],
    ] as const) {
      const args = { ...create, paymentMethodName: "생활비 카드" };
      const fresh = result(
        await ledger([], { expense: status }).tools.call("create_expense", args),
      );
      expect(fresh).toMatchObject({ error: { code }, paymentMethodCreated: true });
      const known = ledger(["생활비 카드"], { expense: status });
      expect(result(await known.tools.call("create_expense", args))).not.toHaveProperty(
        "paymentMethodCreated",
      );
    }
  });

  test("목록은 표기만 다른 이름으로도 거르고 결제수단을 만들지 않는다", async () => {
    const { tools, requests, writes } = ledger(["다른 카드", "KB Card"]);
    await tools.call("list_expenses", { paymentMethodName: " kb  card " });
    expect(requests.at(-1)?.url.pathname).toEndWith("/expenses");
    expect(requests.at(-1)?.url.searchParams.get("paymentMethodId")).toBe(
      "66666666-6666-4666-8666-666666666662",
    );
    await tools.call("list_expenses", {});
    expect(requests.at(-1)?.url.searchParams.has("paymentMethodId")).toBe(false);
    expect(writes()).toEqual([]);
  });

  test("목록에 없는 이름으로 거르면 지출을 조회하지 않고 고를 수 있는 이름을 알린다", async () => {
    for (const [names, listed] of [
      [["생활비 카드", "용돈 계좌"], "생활비 카드, 용돈 계좌"],
      [[], "없음"],
    ] as const) {
      const { tools, requests } = ledger([...names]);
      const { error } = result(await tools.call("list_expenses", { paymentMethodName: "없는 카드" }));
      expect(error.code).toBe("ACCOUNTBOOK_PAYMENT_METHOD_NOT_FOUND");
      expect(error.message).toEndWith(`선택 가능한 이름: ${listed}`);
      expect(requests.map((item) => item.method)).toEqual(["GET"]);
    }
  });
});

describe("MCP 가계부 도구", () => {
  test("삭제는 확인한 대상 필드를 모두 받고 한 건의 DELETE만 보낸다", async () => {
    const preview = {
      transactionUuid: RECORD,
      confirmed: true,
      date: "2026-09-30T12:00:00",
      amount: 100,
      description: "예시 기록",
      categoryName: "예시 분류",
    };
    for (const type of ["expense", "income"]) {
      const args = { ...preview, ...(type === "expense" ? { recurringExpenseUuid: null } : {}) };
      const { tools, requests } = setup(undefined, FAMILY);
      for (const field of ["date", "amount", "description", "categoryName"]) {
        const missing: Record<string, unknown> = { ...args };
        delete missing[field];
        expect(result(await tools.call(`delete_${type}`, missing)).error.code).toBe(
          "ACCOUNTBOOK_INVALID_INPUT",
        );
      }
      expect(
        result(await tools.call(`delete_${type}`, { ...args, transactionUuids: [RECORD] })).error
          .code,
      ).toBe("ACCOUNTBOOK_INVALID_INPUT");
      expect(requests).toHaveLength(0);
      expect(result(await tools.call(`delete_${type}`, args)).deleted).toBe(true);
      expect(requests.map((request) => request.method)).toEqual(["GET", "GET", "DELETE"]);
      expect(requests[2].url).toEndWith(`/${type}s/${RECORD}`);
      expect(requests[2].method).toBe("DELETE");
      expect(requests[2].body).toBeUndefined();
    }
  });

  test("잘못된 성공 응답은 성공 내역으로 반환하지 않는다", async () => {
    for (const name of [
      "list_families",
      "list_categories",
      "list_expenses",
      "get_expense",
      "update_expense",
      "delete_expense",
    ]) {
      for (const data of [
        undefined,
        { data: { items: "invalid" } },
        { data: { items: [] } },
        { data: null },
      ]) {
        if (name === "delete_expense" && (data === undefined || data.data === null)) continue;
        const tools = new AccountbookTools(
          new AccountbookClient(
            { apiBaseUrl: BASE, apiToken: TOKEN },
            async () => new Response(JSON.stringify(data ?? {})),
          ),
          FAMILY,
        );
        const args =
          name === "get_expense"
            ? { transactionUuid: RECORD }
            : name === "update_expense"
              ? { transactionUuid: RECORD, confirmed: true, amount: 200 }
              : name === "delete_expense"
                ? {
                    transactionUuid: RECORD,
                    confirmed: true,
                    date: "2026-09-30T12:00:00",
                    amount: 100,
                    description: "예시 기록",
                    categoryName: "예시 분류",
                    recurringExpenseUuid: null,
                  }
                : {};
        // 변경 요청이 2xx 로 끝났는데 본문을 읽지 못하면 실패가 아니라 결과를 모르는 것이다.
        expect(result(await tools.call(name, args)).error.code).toBe(
          name === "update_expense"
            ? "ACCOUNTBOOK_OUTCOME_UNKNOWN"
            : "ACCOUNTBOOK_INVALID_RESPONSE",
        );
      }
    }
  });

  test("변경 요청을 보낸 뒤의 연결 실패와 5xx 는 결과를 모르는 오류다", async () => {
    for (const failure of ["network", 502] as const) {
      const methods: string[] = [];
      const tools = new AccountbookTools(
        new AccountbookClient({ apiBaseUrl: BASE, apiToken: TOKEN }, async (_input, init) => {
          const method = init?.method ?? "GET";
          methods.push(method);
          if (method === "GET") throw new Error("unexpected read");
          if (failure === "network") throw new Error("socket closed");
          return new Response("{}", { status: failure });
        }),
        FAMILY,
      );
      const response = await tools.call("update_expense", {
        transactionUuid: RECORD,
        confirmed: true,
        amount: 200,
      });
      expect(result(response).error.code).toBe("ACCOUNTBOOK_OUTCOME_UNKNOWN");
      expect(methods).toEqual(["PUT"]);
    }
    for (const failure of ["network", 502] as const) {
      const tools = new AccountbookTools(
        new AccountbookClient({ apiBaseUrl: BASE, apiToken: TOKEN }, async () => {
          if (failure === "network") throw new Error("socket closed");
          return new Response("{}", { status: failure });
        }),
        FAMILY,
      );
      // 쓰기 전 카테고리 조회가 실패하면 아무것도 보내지 않았으므로 다시 시도할 수 있는 오류다.
      const response = await tools.call("create_expense", {
        amount: 100,
        date: "2026-09-30T12:00:00",
        categoryName: "예시 분류",
      });
      expect(result(response).error.code).toBe(
        failure === "network" ? "ACCOUNTBOOK_NETWORK" : "ACCOUNTBOOK_UNAVAILABLE",
      );
    }
  });
  test("가족이 하나면 자동 선택하고 이름을 카테고리 UUID로 변환한다", async () => {
    const { tools, requests } = setup();
    expect(result(await tools.call("list_families", {})).defaultFamilyUuid).toBe(FAMILY);
    expect(result(await tools.call("list_categories", {}))[0].uuid).toBe(CATEGORY);
    for (const type of ["expense", "income"]) {
      const response = await tools.call(`create_${type}`, {
        amount: 100,
        date: "2026-09-30T12:00:00",
        categoryName: "예시 분류",
      });
      expect(response).not.toHaveProperty("isError");
      expect(requests.at(-1)?.method).toBe("POST");
      expect(requests.at(-1)?.url).toEndWith(`/${type}s`);
      expect(requests.at(-1)?.body).toEqual({
        amount: 100,
        date: "2026-09-30T12:00:00",
        categoryUuid: type === "expense" ? CATEGORY : INCOME_CATEGORY,
      });
    }
  });

  test("카테고리 목록은 종류를 보존한다", async () => {
    const { tools } = setup(undefined, FAMILY);
    expect(result(await tools.call("list_categories", {}))).toEqual([
      { uuid: CATEGORY, name: "예시 분류", type: "EXPENSE", excludeFromBudget: false },
      { uuid: INCOME_CATEGORY, name: "예시 분류", type: "INCOME", excludeFromBudget: false },
      { uuid: RECORD, name: "수입 전용", type: "INCOME", excludeFromBudget: false },
      { uuid: FAMILY, name: "지출 전용", type: "EXPENSE", excludeFromBudget: false },
    ]);
  });

  test("종류가 없거나 잘못된 카테고리 응답은 사용하지 않는다", async () => {
    for (const type of [undefined, "OTHER"]) {
      const tools = new AccountbookTools(
        new AccountbookClient({ apiBaseUrl: BASE, apiToken: TOKEN }, async () =>
          json([{ uuid: CATEGORY, name: "예시 분류", type, excludeFromBudget: false }]),
        ),
        FAMILY,
      );
      const response = result(await tools.call("list_categories", {}));
      expect(response.error.code).toBe("ACCOUNTBOOK_INVALID_RESPONSE");
    }
  });

  test("카테고리 목록은 예산 제외 표시를 그대로 돌려주고 다른 칸은 넘기지 않는다", async () => {
    const tools = new AccountbookTools(
      new AccountbookClient({ apiBaseUrl: BASE, apiToken: TOKEN }, async () =>
        json([
          {
            uuid: CATEGORY,
            name: "예시 분류",
            type: "EXPENSE",
            excludeFromBudget: true,
            color: "#000000",
            icon: "example",
            createdAt: "2026-09-30T12:00:00",
          },
          {
            uuid: INCOME_CATEGORY,
            name: "예시 수입",
            type: "INCOME",
            excludeFromBudget: false,
            color: "#ffffff",
            icon: "example",
            updatedAt: "2026-09-30T12:00:00",
          },
        ]),
      ),
      FAMILY,
    );
    expect(result(await tools.call("list_categories", {}))).toEqual([
      { uuid: CATEGORY, name: "예시 분류", type: "EXPENSE", excludeFromBudget: true },
      { uuid: INCOME_CATEGORY, name: "예시 수입", type: "INCOME", excludeFromBudget: false },
    ]);
  });

  test("예산 제외 표시가 없거나 boolean 이 아닌 카테고리 응답은 사용하지 않는다", async () => {
    for (const excludeFromBudget of [undefined, "true", null]) {
      const tools = new AccountbookTools(
        new AccountbookClient({ apiBaseUrl: BASE, apiToken: TOKEN }, async () =>
          json([{ uuid: CATEGORY, name: "예시 분류", type: "EXPENSE", excludeFromBudget }]),
        ),
        FAMILY,
      );
      const response = result(await tools.call("list_categories", {}));
      expect({ excludeFromBudget, code: response.error?.code }).toEqual({
        excludeFromBudget,
        code: "ACCOUNTBOOK_INVALID_RESPONSE",
      });
    }
  });

  test("등록과 수정은 같은 종류의 이름과 UUID만 선택한다", async () => {
    for (const type of ["expense", "income"]) {
      const expectedUuid = type === "expense" ? CATEGORY : INCOME_CATEGORY;
      const wrongUuid = type === "expense" ? INCOME_CATEGORY : CATEGORY;
      for (const action of ["create", "update"]) {
        for (const selector of [{ categoryName: "예시 분류" }, { categoryUuid: expectedUuid }]) {
          const { tools, requests } = setup(undefined, FAMILY);
          const response = await tools.call(`${action}_${type}`, {
            amount: 100,
            date: "2026-09-30T12:00:00",
            ...(action === "update" ? { transactionUuid: RECORD, confirmed: true } : {}),
            ...selector,
          });
          expect(response).not.toHaveProperty("isError");
          expect(requests.at(-1)?.body?.categoryUuid).toBe(expectedUuid);
        }
        for (const selector of [
          { categoryUuid: wrongUuid },
          { categoryName: type === "expense" ? "수입 전용" : "지출 전용" },
        ]) {
          const { tools, requests } = setup(undefined, FAMILY);
          const response = await tools.call(`${action}_${type}`, {
            amount: 100,
            date: "2026-09-30T12:00:00",
            ...(action === "update" ? { transactionUuid: RECORD, confirmed: true } : {}),
            ...selector,
          });
          expect(response).toHaveProperty("isError", true);
          expect(result(response).error.code).toBe("ACCOUNTBOOK_CATEGORY_SELECTION");
          expect(result(response).error.message).toContain("예시 분류");
          if (type === "expense") expect(result(response).error.message).not.toContain("수입 전용");
          expect(requests.every((request) => request.method === "GET")).toBe(true);
        }
      }
    }
  });

  test("카테고리 UUID와 이름을 함께 받으면 같은 카테고리일 때만 쓴다", async () => {
    for (const action of ["create", "update"]) {
      const base = {
        amount: 100,
        date: "2026-09-30T12:00:00",
        ...(action === "update" ? { transactionUuid: RECORD, confirmed: true } : {}),
      };
      const { tools, requests } = setup(undefined, FAMILY);
      const response = await tools.call(`${action}_expense`, {
        ...base,
        categoryUuid: CATEGORY,
        categoryName: "예시 분류",
      });
      expect(response).not.toHaveProperty("isError");
      expect(requests.at(-1)?.body?.categoryUuid).toBe(CATEGORY);

      const mismatch = setup(undefined, FAMILY);
      const rejected = await mismatch.tools.call(`${action}_expense`, {
        ...base,
        categoryUuid: CATEGORY,
        categoryName: "지출 전용",
      });
      expect(result(rejected).error.code).toBe("ACCOUNTBOOK_CATEGORY_SELECTION");
      expect(result(rejected).error.message).toContain("서로 다른 카테고리");
      expect(mismatch.requests.every((request) => request.method === "GET")).toBe(true);

      // 같은 카테고리를 가리켜도 종류가 다르면 불일치가 아니라 종류 안내다.
      const wrongType = setup(undefined, FAMILY);
      const typeRejected = await wrongType.tools.call(`${action}_expense`, {
        ...base,
        categoryUuid: INCOME_CATEGORY,
        categoryName: "수입 전용",
      });
      expect(result(typeRejected).error.code).toBe("ACCOUNTBOOK_CATEGORY_SELECTION");
      expect(result(typeRejected).error.message).not.toContain("서로 다른 카테고리");
    }
  });

  test("가족이 없거나 여럿이면 자동 변경하지 않고 선택 오류를 반환한다", async () => {
    for (const families of [
      [],
      [
        { uuid: FAMILY, name: "첫 가족" },
        { uuid: CATEGORY, name: "둘째 가족" },
      ],
    ]) {
      const { tools, requests } = setup(families);
      const response = result(await tools.call("list_expenses", {}));
      expect(response.error.code).toBe(
        families.length ? "ACCOUNTBOOK_FAMILY_SELECTION" : "ACCOUNTBOOK_NO_FAMILY",
      );
      expect(requests).toHaveLength(1);
    }
  });

  test("조회는 가족과 기간, 개수, 페이지를 전달하며 빈 목록을 반환한다", async () => {
    const { tools, requests } = setup(undefined, FAMILY);
    for (const collection of ["expenses", "incomes"]) {
      const r = result(
        await tools.call(`list_${collection}`, {
          startDate: "2026-09-01",
          endDate: "2026-09-30",
          limit: 5,
          page: 2,
        }),
      );
      expect(r.items).toEqual([]);
      const url = new URL(requests.at(-1)!.url);
      expect(url.searchParams.get("size")).toBe("5");
      expect(url.searchParams.get("page")).toBe("2");
      expect(url.searchParams.get("startDate")).toBe("2026-09-01");
      expect(url.searchParams.get("endDate")).toBe("2026-09-30");
    }
  });

  test("수정과 삭제는 confirmed 없이 API를 호출하지 않는다", async () => {
    const { tools, requests } = setup(undefined, FAMILY);
    for (const type of ["expense", "income"]) {
      for (const action of ["update", "delete"]) {
        const r = result(
          await tools.call(`${action}_${type}`, { transactionUuid: RECORD, amount: 200 }),
        );
        expect(r.error.code).toBe("ACCOUNTBOOK_INVALID_INPUT");
      }
      expect(requests).toHaveLength(0);
      expect(result(await tools.call(`get_${type}`, { transactionUuid: RECORD })).uuid).toBe(
        RECORD,
      );
      await tools.call(`update_${type}`, {
        transactionUuid: RECORD,
        confirmed: true,
        description: "예시 변경",
      });
      expect(requests.at(-1)?.method).toBe("PUT");
      expect(requests.at(-1)?.body).toEqual({ description: "예시 변경" });
      expect(
        result(
          await tools.call(`delete_${type}`, {
            transactionUuid: RECORD,
            confirmed: true,
            date: "2026-09-30T12:00:00",
            amount: 100,
            description: "예시 기록",
            categoryName: "예시 분류",
            ...(type === "expense" ? { recurringExpenseUuid: null } : {}),
          }),
        ).deleted,
      ).toBe(true);
      expect(requests.at(-1)?.method).toBe("DELETE");
      requests.length = 0;
    }
  });

  test("잘못된 금액·날짜·가족·확인·기간을 호출 전에 차단한다", async () => {
    const { tools, requests } = setup(undefined, FAMILY);
    for (const patch of [
      { amount: 0 },
      { amount: 1.001 },
      { date: "2026-02-30T12:00:00" },
      { date: "2026-09-30T24:00:00" },
      { familyUuid: "../other" },
    ]) {
      expect(
        result(
          await tools.call("create_expense", {
            amount: 100,
            date: "2026-09-30T12:00:00",
            categoryName: "예시 분류",
            ...patch,
          }),
        ).error.code,
      ).toBe("ACCOUNTBOOK_INVALID_INPUT");
    }
    expect(
      result(await tools.call("list_expenses", { startDate: "2026-09-30", endDate: "2026-09-01" }))
        .error.code,
    ).toBe("ACCOUNTBOOK_INVALID_INPUT");
    expect(
      result(await tools.call("update_expense", { transactionUuid: RECORD, confirmed: true })).error
        .code,
    ).toBe("ACCOUNTBOOK_INVALID_INPUT");
    expect(result(await tools.call("list_expenses", { limit: 101 })).error.code).toBe(
      "ACCOUNTBOOK_INVALID_INPUT",
    );
    expect(requests).toHaveLength(0);
  });

  test("다른 profile의 토큰과 기본 가족이 섞이지 않는다", async () => {
    const seen: string[] = [];
    for (const [token, family] of [
      [TOKEN, FAMILY],
      [`fab_${"y".repeat(43)}`, CATEGORY],
    ]) {
      const tools = new AccountbookTools(
        new AccountbookClient({ apiBaseUrl: BASE, apiToken: token }, async (input, init) => {
          seen.push(`${String(input)} ${new Headers(init?.headers).get("Authorization")}`);
          return json({ items: [] });
        }),
        family,
      );
      await tools.call("list_expenses", {});
    }
    expect(seen[0]).toContain(FAMILY);
    expect(seen[0]).toContain(TOKEN);
    expect(seen[1]).toContain(CATEGORY);
    expect(seen[1]).not.toContain(TOKEN);
  });

  test("오류 응답 본문과 예외 대신 안정 코드를 반환한다", async () => {
    for (const [status, code] of [
      [401, "ACCOUNTBOOK_UNAUTHORIZED"],
      [403, "ACCOUNTBOOK_FORBIDDEN"],
      [404, "ACCOUNTBOOK_NOT_FOUND"],
      [422, "ACCOUNTBOOK_BAD_REQUEST"],
      [503, "ACCOUNTBOOK_UNAVAILABLE"],
    ] as const) {
      const tools = new AccountbookTools(
        new AccountbookClient(
          { apiBaseUrl: BASE, apiToken: TOKEN },
          async () => new Response(TOKEN, { status }),
        ),
        FAMILY,
      );
      const response = await tools.call("list_expenses", {});
      expect(result(response).error.code).toBe(code);
      expect(response.content[0].text).not.toContain(TOKEN);
    }
    const tools = new AccountbookTools(
      new AccountbookClient({ apiBaseUrl: BASE, apiToken: TOKEN }, async () => {
        throw new Error(TOKEN);
      }),
      FAMILY,
    );
    expect(result(await tools.call("list_incomes", {})).error.code).toBe("ACCOUNTBOOK_NETWORK");
  });
});

describe("예산 요약 도구", () => {
  const ITEM_A = "55555555-5555-4555-8555-555555555555";
  const ITEM_B = "66666666-6666-4666-8666-666666666666";
  const UNLISTED = "77777777-7777-4777-8777-777777777777";
  const summary = (items: unknown[] = []) => ({
    year: 2026,
    month: 10,
    total: { spent: 300000, limit: 1000000 },
    living: { spent: 120000, limit: 400000 },
    allocationExceeded: false,
    items,
  });
  const budgetItems = [
    {
      uuid: ITEM_B,
      name: "예시 항목 둘",
      monthlyLimit: 0,
      categoryUuids: [UNLISTED],
      createdAt: "2026-09-02T12:00:00",
      updatedAt: "2026-09-02T12:00:00",
    },
    {
      uuid: ITEM_A,
      name: "예시 항목 하나",
      monthlyLimit: 600000,
      categoryUuids: [INCOME_CATEGORY, CATEGORY],
      createdAt: "2026-09-01T12:00:00",
      updatedAt: "2026-09-01T12:00:00",
    },
  ];

  function budgetSetup(responses: { summary?: Response; items?: unknown[] }) {
    const requests: string[] = [];
    const tools = new AccountbookTools(
      new AccountbookClient({ apiBaseUrl: BASE, apiToken: TOKEN }, async (input) => {
        const url = String(input);
        requests.push(url);
        if (url.includes("/dashboard/budget-summary"))
          return responses.summary ?? json(summary());
        if (url.endsWith("/budget-items")) return json(responses.items ?? budgetItems);
        if (url.endsWith("/categories"))
          return json([
            { uuid: CATEGORY, name: "예시 분류", type: "EXPENSE", excludeFromBudget: false },
            { uuid: INCOME_CATEGORY, name: "예시 수입", type: "INCOME", excludeFromBudget: true },
          ]);
        throw new Error(`예상하지 않은 요청: ${url}`);
      }),
      FAMILY,
    );
    return { tools, requests };
  }

  test("서버 순서대로 항목과 카테고리 이름을 짝지어 숫자 금액으로 돌려준다", async () => {
    const { tools, requests } = budgetSetup({
      summary: json(
        summary([
          { budgetItemUuid: ITEM_A, name: "예시 항목 하나", limit: 600000, spent: "180000.00" },
          { budgetItemUuid: ITEM_B, name: "예시 항목 둘", limit: 0, spent: 0 },
        ]),
      ),
    });
    expect(result(await tools.call("get_budget_summary", { month: "2026-10" }))).toEqual({
      month: "2026-10",
      total: { spent: 300000, limit: 1000000, remaining: 700000 },
      living: { spent: 120000, limit: 400000, remaining: 280000 },
      allocationExceeded: false,
      items: [
        {
          uuid: ITEM_A,
          name: "예시 항목 하나",
          limit: 600000,
          spent: 180000,
          remaining: 420000,
          categories: [
            { uuid: INCOME_CATEGORY, name: "예시 수입" },
            { uuid: CATEGORY, name: "예시 분류" },
          ],
        },
        {
          uuid: ITEM_B,
          name: "예시 항목 둘",
          limit: 0,
          spent: 0,
          remaining: null,
          categories: [{ uuid: UNLISTED, name: null }],
        },
      ],
    });
    expect(requests).toEqual([
      `${BASE}/families/${FAMILY}/dashboard/budget-summary?year=2026&month=10`,
      `${BASE}/families/${FAMILY}/budget-items`,
      `${BASE}/families/${FAMILY}/categories`,
    ]);
  });

  // 전체, 생활비, 항목에 같은 한도와 쓴 돈을 넣고 세 자리의 남은 돈을 함께 본다.
  async function remainings(line: { spent: number | string; limit: number | string }) {
    const { tools } = budgetSetup({
      summary: json({
        ...summary([{ budgetItemUuid: ITEM_A, name: "예시", ...line }]),
        total: line,
        living: line,
      }),
    });
    const response = result(await tools.call("get_budget_summary", { month: "2026-10" }));
    return [response.total, response.living, response.items[0]].map((entry) => entry.remaining);
  }

  test("한도보다 적게 썼으면 남은 돈은 양수다", async () => {
    expect(await remainings({ spent: 30000, limit: 100000 })).toEqual([70000, 70000, 70000]);
  });

  test("한도만큼 썼으면 남은 돈은 0 이다", async () => {
    expect(await remainings({ spent: 100000, limit: 100000 })).toEqual([0, 0, 0]);
  });

  test("한도를 넘게 썼으면 남은 돈은 음수 그대로다", async () => {
    expect(await remainings({ spent: 130000, limit: 100000 })).toEqual([-30000, -30000, -30000]);
  });

  test("한도가 0 이면 쓴 돈이 있든 없든 남은 돈은 null 이다", async () => {
    expect(await remainings({ spent: 0, limit: 0 })).toEqual([null, null, null]);
    expect(await remainings({ spent: "30000.00", limit: "0.00" })).toEqual([null, null, null]);
  });

  test("월 예산이 있는데 생활비 한도가 0 이면 생활비로 쓴 만큼 넘었다고 알려 준다", async () => {
    const { tools } = budgetSetup({
      summary: json({ ...summary(), living: { spent: 120000, limit: 0 } }),
    });
    const response = result(await tools.call("get_budget_summary", { month: "2026-10" }));
    expect(response.total.remaining).toBe(700000);
    expect(response.living).toEqual({ spent: 120000, limit: 0, remaining: -120000 });
  });

  test("소수 금액의 남은 돈은 부동소수점 오차 없이 둘째 자리까지다", async () => {
    expect(await remainings({ spent: "0.10", limit: "0.30" })).toEqual([0.2, 0.2, 0.2]);
  });

  test("가족이 여럿인데 고르지 않으면 예산을 읽지 않고 가족 선택 오류로 끝난다", async () => {
    const { tools, requests } = setup([
      { uuid: FAMILY, name: "첫 가족" },
      { uuid: CATEGORY, name: "둘째 가족" },
    ]);
    const response = await tools.call("get_budget_summary", { month: "2026-10" });
    expect(response).toHaveProperty("isError", true);
    expect(result(response).error.code).toBe("ACCOUNTBOOK_FAMILY_SELECTION");
    expect(requests.map((request) => request.url)).toEqual([`${BASE}/families`]);
  });

  test("가족이 없으면 예산을 읽지 않고 가족 없음 오류로 끝난다", async () => {
    const { tools, requests } = setup([]);
    const response = await tools.call("get_budget_summary", { month: "2026-10" });
    expect(response).toHaveProperty("isError", true);
    expect(result(response).error.code).toBe("ACCOUNTBOOK_NO_FAMILY");
    expect(requests.map((request) => request.url)).toEqual([`${BASE}/families`]);
  });

  test("한 자리 달은 앞자리 0 없이 요청한다", async () => {
    const { tools, requests } = budgetSetup({});
    const response = result(await tools.call("get_budget_summary", { month: "2026-03" }));
    expect(response.month).toBe("2026-03");
    expect(response.items).toEqual([]);
    expect(requests[0]).toEndWith("/dashboard/budget-summary?year=2026&month=3");
  });

  test("연동 토큰이 예산 경로를 허용받기 전이면 FORBIDDEN 이다", async () => {
    const { tools, requests } = budgetSetup({ summary: new Response(TOKEN, { status: 403 }) });
    const response = await tools.call("get_budget_summary", { month: "2026-10" });
    expect(result(response).error.code).toBe("ACCOUNTBOOK_FORBIDDEN");
    expect(response.content[0].text).not.toContain(TOKEN);
    expect(requests).toHaveLength(1);
  });

  test("요약의 항목이 예산 항목 목록에 없으면 응답 오류다", async () => {
    const { tools } = budgetSetup({
      summary: json(summary([{ budgetItemUuid: ITEM_A, name: "예시", limit: 1, spent: 1 }])),
      items: budgetItems.filter((item) => item.uuid !== ITEM_A),
    });
    expect(
      result(await tools.call("get_budget_summary", { month: "2026-10" })).error.code,
    ).toBe("ACCOUNTBOOK_INVALID_RESPONSE");
  });

  test("음수이거나 숫자가 아닌 금액은 응답 오류다", async () => {
    const item = { budgetItemUuid: ITEM_A, name: "예시", limit: 1, spent: 1 };
    const cases: Array<[string, unknown]> = [
      ["total 음수", { ...summary(), total: { spent: -1, limit: 0 } }],
      ["living 음수 문자열", { ...summary(), living: { spent: 0, limit: "-1" } }],
      ["항목 숫자 아닌 문자열", summary([{ ...item, spent: "abc" }])],
      ["항목 금액 null", summary([{ ...item, limit: null }])],
    ];
    for (const [label, data] of cases) {
      const { tools } = budgetSetup({ summary: json(data) });
      const response = result(await tools.call("get_budget_summary", { month: "2026-10" }));
      expect({ label, code: response.error?.code }).toEqual({
        label,
        code: "ACCOUNTBOOK_INVALID_RESPONSE",
      });
    }
  });

  test("month 가 없거나 잘못되면 요청 없이 입력 오류다", async () => {
    const { tools, requests } = budgetSetup({});
    for (const args of [{}, { month: "2026-13" }, { month: "2026-1" }]) {
      expect(result(await tools.call("get_budget_summary", args)).error.code).toBe(
        "ACCOUNTBOOK_INVALID_INPUT",
      );
    }
    expect(requests).toHaveLength(0);
  });
});
