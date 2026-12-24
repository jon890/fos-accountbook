import { describe, expect, test } from "bun:test";
import { AccountbookClient } from "./client.ts";
import { AccountbookTools } from "./tools.ts";

const FAMILY = "11111111-1111-4111-8111-111111111111";
const CATEGORY = "22222222-2222-4222-8222-222222222222";
const INCOME_CATEGORY = "44444444-4444-4444-8444-444444444444";
const TOKEN = `fab_${"x".repeat(43)}`;
const BASE = "https://accountbook.example.com/api/v1";
const CARD = "66666666-6666-4666-8666-666666666661";
const NOW = new Date("2026-08-20T03:00:00Z");
const json = (data: unknown, status = 200) => new Response(JSON.stringify({ data }), { status });
const result = (r: Awaited<ReturnType<AccountbookTools["call"]>>) => JSON.parse(r.content[0].text);

type Row = Record<string, unknown>;
const row = (rowIndex: number, patch: Row = {}) => ({
  rowIndex,
  type: "expense",
  amount: 12000,
  description: "예시 상점",
  paymentMethod: "예시 카드",
  categoryName: "예시 분류",
  confidence: { amount: "high", description: "high", date: "medium" },
  evidence: { amountText: "-12,000원", detailText: "예시 상점 | 예시 카드" },
  ...patch,
});
const day = (patch: Row = {}) => ({
  date: "2026-08-19",
  dateSource: "received-date",
  dateEvidence: { screenMonth: 8, screenDay: 19, yearSource: "received-date" },
  completeness: "complete",
  expectedTotals: { expense: 12000, income: 500 },
  transactions: [
    row(1),
    row(2, { type: "income", amount: 500, description: "예시 입금", paymentMethod: null }),
  ],
  ...patch,
});

function setup(
  options: {
    existing?: Row[];
    existingIncomes?: Row[];
    failPostAt?: number;
    failStatus?: number;
    throwOnPost?: boolean;
    paymentMethods?: string[];
    failPaymentMethod?: "network" | number;
  } = {},
) {
  // 가계부 서버의 결제수단 목록이다. 대소문자와 공백만 다른 이름은 있는 것을 준다.
  const paymentMethods = (options.paymentMethods ?? []).map((name, index) => ({
    uuid: `66666666-6666-4666-8666-66666666666${index + 1}`,
    name,
  }));
  const requests: Array<{ url: string; method: string; body?: Row }> = [];
  let posts = 0;
  const tools = new AccountbookTools(
    new AccountbookClient({ apiBaseUrl: BASE, apiToken: TOKEN }, async (input, init) => {
      const url = String(input);
      const method = init?.method ?? "GET";
      const body = init?.body ? JSON.parse(String(init.body)) : undefined;
      requests.push({ url, method, body });
      if (url.endsWith("/categories")) return json([
        { uuid: CATEGORY, name: "예시 분류", type: "EXPENSE", excludeFromBudget: false },
        { uuid: INCOME_CATEGORY, name: "예시 분류", type: "INCOME", excludeFromBudget: false },
        { uuid: FAMILY, name: "지출 전용", type: "EXPENSE", excludeFromBudget: false },
        { uuid: FAMILY, name: "수입 전용", type: "INCOME", excludeFromBudget: false },
      ]);
      if (url.endsWith("/payment-methods")) {
        if (method === "GET") return json(paymentMethods);
        if (options.failPaymentMethod === "network") throw new Error(TOKEN);
        if (options.failPaymentMethod) return new Response("{}", { status: options.failPaymentMethod });
        const name = String(body.name);
        const found = paymentMethods.find((item) => item.name.toLowerCase() === name.toLowerCase());
        if (found) return json({ ...found, created: false });
        const uuid = `66666666-6666-4666-8666-66666666666${paymentMethods.length + 1}`;
        paymentMethods.push({ uuid, name });
        return json({ uuid, name, created: true }, 201);
      }
      if (method === "POST") {
        posts++;
        if (posts === options.failPostAt) {
          if (options.throwOnPost) throw new Error(TOKEN);
          return new Response("{}", { status: options.failStatus ?? 503 });
        }
        return json({ uuid: `33333333-3333-4333-8333-33333333333${posts}` });
      }
      const all = url.includes("/expenses?")
        ? (options.existing ?? [])
        : (options.existingIncomes ?? []);
      // Serve one record per page so the lookup has to follow pagination.
      const page = Number(new URL(url).searchParams.get("page"));
      return json({
        items: all.slice(page, page + 1),
        totalPages: all.length,
        currentPage: page,
        totalElements: all.length,
      });
    }),
    FAMILY,
    () => NOW,
  );
  const writes = (paymentMethod: boolean) =>
    requests.filter(
      (request) =>
        request.method === "POST" && request.url.endsWith("/payment-methods") === paymentMethod,
    );
  const posted = () => writes(false);
  const added = () => writes(true).map((request) => request.body?.name);
  // 등록한 지출을 가계부가 돌려주는 모양으로 바꾼다.
  const stored = (index: number, uuid: string): Row => {
    const { paymentMethodUuid, ...body } = posted()[index]!.body!;
    const method = paymentMethods.find((item) => item.uuid === paymentMethodUuid);
    return { uuid, ...body, paymentMethodUuid: method?.uuid ?? null, paymentMethodName: method?.name ?? null };
  };
  return { tools, requests, posted, added, stored };
}

async function blockers(patch: Row, options?: Parameters<typeof setup>[0]) {
  const { tools, posted } = setup(options);
  const preview = result(await tools.call("preview_screenshot_import", { days: [day(patch)] }));
  expect(preview.submissionReady).toBe(false);
  const submitted = result(
    await tools.call("submit_screenshot_import", {
      days: [day(patch)],
      confirmBatchId: preview.batchId,
      confirmed: true,
    }),
  );
  expect(submitted.error.code).toBe("ACCOUNTBOOK_IMPORT_NOT_SUBMITTABLE");
  expect(posted()).toHaveLength(0);
  return preview.blockers as string[];
}

describe("토스 화면 가져오기 도구", () => {
  test("미리보기는 합계를 검증하고 등록 요청을 보내지 않는다", async () => {
    const { tools, posted } = setup();
    const preview = result(await tools.call("preview_screenshot_import", { days: [day()] }));
    expect(preview.submissionReady).toBe(true);
    expect(preview.batchId).toMatch(/^toss-[a-f0-9]{16}$/);
    expect(preview.blockers).toEqual([]);
    expect(preview.warnings).toContain("2026-08-19:year_inferred_from_received_date");
    expect(preview.days[0]).toMatchObject({
      status: "exact",
      selected: true,
      expenseCount: 1,
      incomeCount: 1,
      calculatedTotals: { expense: 12000, income: 500 },
    });
    expect(preview.candidates[0]).toMatchObject({
      description: "예시 상점",
      paymentMethodName: "예시 카드",
    });
    expect(preview.candidates[0]).not.toHaveProperty("categoryUuid");
    expect(posted()).toHaveLength(0);
  });

  test("확인한 묶음과 같은 내용만 날짜 정오로 등록한다", async () => {
    const { tools, posted } = setup();
    const { batchId } = result(await tools.call("preview_screenshot_import", { days: [day()] }));
    const done = result(
      await tools.call("submit_screenshot_import", {
        days: [day()],
        confirmBatchId: batchId,
        confirmed: true,
      }),
    );
    expect(done).toMatchObject({ batchId, status: "completed", submitted: 2 });
    expect(posted().map((request) => request.url.split("/").at(-1))).toEqual([
      "expenses",
      "incomes",
    ]);
    expect(posted()[0]!.body).toEqual({
      categoryUuid: CATEGORY,
      amount: 12000,
      description: "예시 상점",
      date: "2026-08-19T12:00:00",
      paymentMethodUuid: CARD,
    });
    expect(posted()[1]!.body?.categoryUuid).toBe(INCOME_CATEGORY);
  });

  test("다른 종류의 카테고리와 기본 카테고리는 등록을 막는다", async () => {
    for (const [type, categoryName] of [["expense", "수입 전용"], ["income", "지출 전용"]]) {
      for (const useDefault of [false, true]) {
        const { tools, posted } = setup();
        const days = [
          day({
            expectedTotals: {
              expense: type === "expense" ? 12000 : 0,
              income: type === "income" ? 12000 : 0,
            },
            transactions: [row(1, { type, categoryName: useDefault ? null : categoryName })],
          }),
        ];
        const args = { days, ...(useDefault ? { defaultCategoryName: categoryName } : {}) };
        const preview = result(await tools.call("preview_screenshot_import", args));
        expect(preview.submissionReady).toBe(false);
        expect(preview.blockers[0]).toEndWith(":category_not_found");
        const submitted = result(await tools.call("submit_screenshot_import", {
          ...args,
          confirmBatchId: preview.batchId,
          confirmed: true,
        }));
        expect(submitted.error.code).toBe("ACCOUNTBOOK_IMPORT_NOT_SUBMITTABLE");
        expect(posted()).toHaveLength(0);
      }
    }
  });

  test("미리보기와 다른 내용이나 확인 없는 요청은 등록하지 않는다", async () => {
    const { tools, posted } = setup();
    const { batchId } = result(await tools.call("preview_screenshot_import", { days: [day()] }));
    const changed = day({
      expectedTotals: { expense: 13000, income: 500 },
      transactions: [row(1, { amount: 13000 }), day().transactions[1]],
    });
    const mismatch = result(
      await tools.call("submit_screenshot_import", {
        days: [changed],
        confirmBatchId: batchId,
        confirmed: true,
      }),
    );
    expect(mismatch.error.code).toBe("ACCOUNTBOOK_IMPORT_CONFIRMATION_MISMATCH");
    // The recomputed ID must not leak, or a caller could submit without a preview.
    expect(JSON.stringify(mismatch)).not.toMatch(/toss-[a-f0-9]{16}/);
    for (const patch of [
      { defaultCategoryName: "예시 분류" },
      { familyUuid: "55555555-5555-4555-8555-555555555555" },
    ]) {
      const other = result(
        await tools.call("submit_screenshot_import", {
          days: [day()],
          confirmBatchId: batchId,
          confirmed: true,
          ...patch,
        }),
      );
      expect(other.error.code).toBe("ACCOUNTBOOK_IMPORT_CONFIRMATION_MISMATCH");
    }
    const unconfirmed = result(
      await tools.call("submit_screenshot_import", { days: [day()], confirmBatchId: batchId }),
    );
    expect(unconfirmed.error.code).toBe("ACCOUNTBOOK_INVALID_INPUT");
    expect(posted()).toHaveLength(0);
  });

  test("합계 불일치와 낮은 신뢰도, 읽지 못한 요약은 등록을 막는다", async () => {
    expect(await blockers({ expectedTotals: { expense: 11000, income: 500 } })).toContain(
      "2026-08-19:daily_totals_mismatch",
    );
    expect(await blockers({ expectedTotals: null })).toContain(
      "2026-08-19:expected_totals_unavailable",
    );
    expect(
      await blockers({
        expectedTotals: { expense: 12000, income: 0 },
        transactions: [
          row(1, { confidence: { amount: "low", description: "high", date: "high" } }),
        ],
      }),
    ).toContain("2026-08-19:low_confidence_required_field");
    expect(
      await blockers({
        expectedTotals: { expense: 24000, income: 0 },
        transactions: [row(1), row(1)],
      }),
    ).toContain("2026-08-19:duplicate_row_index");
    expect(
      await blockers({ expectedTotals: { expense: 0, income: 0 }, transactions: [] }),
    ).toContain("2026-08-19:no_transactions");
    expect(await blockers({ selectedForImport: false })).toEqual(["no_complete_day_selected"]);
    const { tools, requests } = setup();
    const tooLarge = result(
      await tools.call("preview_screenshot_import", {
        days: [
          day({
            expectedTotals: { expense: 10_000_000_000, income: 0 },
            transactions: [row(1, { amount: 10_000_000_000 })],
          }),
        ],
      }),
    );
    expect(tooLarge.error.code).toBe("ACCOUNTBOOK_INVALID_INPUT");
    expect(requests).toHaveLength(0);
  });

  test("잘린 날짜와 미래 날짜, 화면 월일과 다른 날짜는 등록을 막는다", async () => {
    expect(await blockers({ completeness: "partial", selectedForImport: true })).toEqual([
      "no_complete_day_selected",
    ]);
    expect(
      await blockers({
        date: "2026-08-21",
        dateEvidence: { screenMonth: 8, screenDay: 21, yearSource: "received-date" },
      }),
    ).toContain("2026-08-21:date_in_future");
    expect(
      await blockers({
        dateEvidence: { screenMonth: 8, screenDay: 18, yearSource: "received-date" },
      }),
    ).toContain("2026-08-19:date_evidence_mismatch");
    expect(await blockers({ dateSource: "screen" })).toContain("2026-08-19:date_source_mismatch");
    expect(
      await blockers({
        date: "2025-08-20",
        dateEvidence: { screenMonth: 8, screenDay: 20, yearSource: "received-date" },
      }),
    ).toContain("2025-08-20:inferred_year_too_old");
    const { tools } = setup();
    const twice = result(await tools.call("preview_screenshot_import", { days: [day(), day()] }));
    expect(twice.blockers).toContain("2026-08-19:duplicate_date");
  });

  test("카테고리가 없거나 목록에 없으면 등록을 막고 기본 카테고리는 허용한다", async () => {
    const uncategorized = {
      expectedTotals: { expense: 12000, income: 0 },
      transactions: [row(1, { categoryName: null })],
    };
    expect((await blockers(uncategorized))[0]).toEndWith(":category_required");
    expect(
      (
        await blockers({
          ...uncategorized,
          transactions: [row(1, { categoryName: "없는 분류" })],
        })
      )[0],
    ).toEndWith(":category_not_found");
    const { tools } = setup();
    const preview = result(
      await tools.call("preview_screenshot_import", {
        days: [day(uncategorized)],
        defaultCategoryName: "예시 분류",
      }),
    );
    expect(preview.submissionReady).toBe(true);
    expect(preview.candidates[0].categoryName).toBe("예시 분류");
  });

  test("이미 등록된 거래는 건너뛰고 남은 것만 등록한다", async () => {
    const stored = {
      uuid: "44444444-4444-4444-8444-444444444444",
      amount: "12000.00",
      description: "예시 상점 | 예시 카드",
      date: "2026-08-19T12:00:00",
    };
    // A record typed by hand has no payment method and a real time; it is the same purchase.
    const byHand = { ...stored, description: "예시 상점", date: "2026-08-19T09:30:00" };
    for (const existing of [[stored], [{ ...stored, amount: 1 }, byHand]]) {
      const { tools, posted } = setup({ existing });
      const preview = result(await tools.call("preview_screenshot_import", { days: [day()] }));
      expect(preview).toMatchObject({
        submissionReady: true,
        pendingCount: 1,
        alreadyRegisteredCount: 1,
        blockers: [],
      });
      expect(preview.candidates.map((item: Row) => item.existingMatch)).toEqual([true, false]);
      const done = result(
        await tools.call("submit_screenshot_import", {
          days: [day()],
          confirmBatchId: preview.batchId,
          confirmed: true,
        }),
      );
      expect(done.submitted).toBe(1);
      expect(posted().map((request) => request.url.split("/").at(-1))).toEqual(["incomes"]);
    }
  });

  test("같은 금액과 설명이 하루에 여러 건이면 이미 있는 건수만큼만 건너뛴다", async () => {
    const twice = day({
      expectedTotals: { expense: 24000, income: 0 },
      transactions: [row(1), row(2)],
    });
    const stored = {
      uuid: "44444444-4444-4444-8444-444444444444",
      amount: 12000,
      description: "예시 상점 | 예시 카드",
      date: "2026-08-19T12:00:00",
    };
    const { tools, posted } = setup({ existing: [stored] });
    const preview = result(await tools.call("preview_screenshot_import", { days: [twice] }));
    expect(preview).toMatchObject({ pendingCount: 1, alreadyRegisteredCount: 1 });
    await tools.call("submit_screenshot_import", {
      days: [twice],
      confirmBatchId: preview.batchId,
      confirmed: true,
    });
    expect(posted()).toHaveLength(1);
  });

  test("결제수단 있는 행과 없는 행이 같은 설명이어도 다시 보내면 0건이다", async () => {
    const stored = [
      { uuid: "44444444-4444-4444-8444-444444444441", description: "예시 상점" },
      { uuid: "44444444-4444-4444-8444-444444444442", description: "예시 상점 | 예시 카드" },
    ].map((item) => ({ ...item, amount: 12000, date: "2026-08-19T12:00:00" }));
    const rows = [row(1), row(2, { paymentMethod: null })];
    for (const transactions of [rows, [...rows].reverse()]) {
      for (const existing of [stored, [...stored].reverse()]) {
        const { tools } = setup({ existing });
        const days = [day({ expectedTotals: { expense: 24000, income: 0 }, transactions })];
        const preview = result(await tools.call("preview_screenshot_import", { days }));
        expect(preview).toMatchObject({ pendingCount: 0, alreadyRegisteredCount: 2 });
        expect(preview.candidates.map((item: Row) => item.existingMatchKind).sort()).toEqual([
          "exact",
          "exact",
        ]);
      }
    }
  });

  test("이미 등록된 거래는 카테고리가 없어도 막지 않는다", async () => {
    const stored = {
      uuid: "44444444-4444-4444-8444-444444444444",
      amount: 12000,
      description: "예시 상점 | 예시 카드",
      date: "2026-08-19T12:00:00",
    };
    const { tools } = setup({ existing: [stored] });
    const days = [day({ transactions: [row(1, { categoryName: null }), day().transactions[1]] })];
    const preview = result(await tools.call("preview_screenshot_import", { days }));
    expect(preview).toMatchObject({ submissionReady: true, blockers: [], pendingCount: 1 });
  });

  test("등록을 마친 화면을 다시 보내면 아무것도 등록하지 않는다", async () => {
    const existing: Row[] = [];
    const incomes: Row[] = [];
    const { tools, posted, stored } = setup({ existing, existingIncomes: incomes });
    const first = result(await tools.call("preview_screenshot_import", { days: [day()] }));
    const args = { days: [day()], confirmBatchId: first.batchId, confirmed: true };
    expect(result(await tools.call("submit_screenshot_import", args)).submitted).toBe(2);
    existing.push(stored(0, "44444444-4444-4444-8444-444444444444"));
    incomes.push({ uuid: "44444444-4444-4444-8444-444444444445", ...posted()[1]!.body });

    // The ledger changed, so the ID confirmed before no longer authorizes a write.
    const stale = result(await tools.call("submit_screenshot_import", args));
    expect(stale.error.code).toBe("ACCOUNTBOOK_IMPORT_CONFIRMATION_MISMATCH");
    const again = result(await tools.call("preview_screenshot_import", { days: [day()] }));
    expect(again).toMatchObject({
      submissionReady: false,
      pendingCount: 0,
      alreadyRegisteredCount: 2,
      blockers: [],
    });
    const done = result(
      await tools.call("submit_screenshot_import", { ...args, confirmBatchId: again.batchId }),
    );
    expect(done).toMatchObject({ status: "completed", submitted: 0 });
    expect(posted()).toHaveLength(2);
  });

  test("등록 도중 실패한 뒤 다시 미리보기하면 남은 거래만 등록한다", async () => {
    const existing: Row[] = [];
    const { tools, posted, stored } = setup({ existing, failPostAt: 2 });
    const first = result(await tools.call("preview_screenshot_import", { days: [day()] }));
    const args = { days: [day()], confirmBatchId: first.batchId, confirmed: true };
    const partial = result(await tools.call("submit_screenshot_import", args));
    expect(partial.error.code).toBe("ACCOUNTBOOK_IMPORT_PARTIAL");
    existing.push(stored(0, partial.created[0].uuid));
    const again = result(await tools.call("preview_screenshot_import", { days: [day()] }));
    expect(again).toMatchObject({ pendingCount: 1, alreadyRegisteredCount: 1 });
    const done = result(
      await tools.call("submit_screenshot_import", { ...args, confirmBatchId: again.batchId }),
    );
    expect(done.submitted).toBe(1);
    expect(posted().map((request) => request.url.split("/").at(-1))).toEqual([
      "expenses",
      "incomes",
      "incomes",
    ]);
  });

  test("같은 묶음의 등록이 겹치면 하나만 진행한다", async () => {
    const { tools, posted } = setup();
    const { batchId } = result(await tools.call("preview_screenshot_import", { days: [day()] }));
    const args = { days: [day()], confirmBatchId: batchId, confirmed: true };
    const both = await Promise.all([
      tools.call("submit_screenshot_import", args),
      tools.call("submit_screenshot_import", args),
    ]);
    expect(both.map((r) => result(r).status ?? result(r).error.code).sort()).toEqual([
      "ACCOUNTBOOK_IMPORT_IN_PROGRESS",
      "completed",
    ]);
    expect(posted()).toHaveLength(2);
  });

  test("등록 도중 실패하면 다시 보내지 않고 등록된 것과 남은 것을 알린다", async () => {
    const three = day({
      expectedTotals: { expense: 24000, income: 500 },
      transactions: [
        row(1),
        row(2, { description: "다른 상점" }),
        { ...day().transactions[1], rowIndex: 3 },
      ],
    });
    for (const [options, uncertain, remaining] of [
      [{ failPostAt: 2 }, true, 1],
      [{ failPostAt: 2, throwOnPost: true }, true, 1],
      [{ failPostAt: 2, failStatus: 400 }, false, 2],
    ] as const) {
      const { tools, posted } = setup(options);
      const { batchId } = result(await tools.call("preview_screenshot_import", { days: [three] }));
      const response = await tools.call("submit_screenshot_import", {
        days: [three],
        confirmBatchId: batchId,
        confirmed: true,
      });
      const partial = result(response);
      expect(response).toHaveProperty("isError", true);
      expect(partial.error.code).toBe("ACCOUNTBOOK_IMPORT_PARTIAL");
      expect(partial.created).toHaveLength(1);
      expect(partial.uncertain?.description ?? null).toBe(uncertain ? "다른 상점" : null);
      expect(partial.notSubmitted).toHaveLength(remaining);
      expect(posted()).toHaveLength(2);
      expect(response.content[0].text).not.toContain(TOKEN);
    }
  });

  test("첫 요청이 거절되면 부분 등록이 아니라 원래 오류를 알린다", async () => {
    const { tools, posted } = setup({ failPostAt: 1, failStatus: 401 });
    const { batchId } = result(await tools.call("preview_screenshot_import", { days: [day()] }));
    const rejected = result(
      await tools.call("submit_screenshot_import", {
        days: [day()],
        confirmBatchId: batchId,
        confirmed: true,
      }),
    );
    expect(rejected.error.code).toBe("ACCOUNTBOOK_UNAUTHORIZED");
    expect(posted()).toHaveLength(1);
  });
});

describe("토스 화면의 결제수단", () => {
  const record = (index: number, patch: Row = {}) => ({
    uuid: `44444444-4444-4444-8444-44444444444${index}`,
    amount: 12000,
    description: "예시 상점",
    date: "2026-08-19T12:00:00",
    paymentMethodUuid: null,
    paymentMethodName: null,
    ...patch,
  });
  const expenses = (transactions: Row[]) => [
    day({ expectedTotals: { expense: 12000 * transactions.length, income: 0 }, transactions }),
  ];
  const kinds = (preview: Row) =>
    (preview.candidates as Row[]).map((candidate) => candidate.existingMatchKind);
  const submit = async (tools: AccountbookTools, days: unknown[]) => {
    const { batchId } = result(await tools.call("preview_screenshot_import", { days }));
    return result(
      await tools.call("submit_screenshot_import", {
        days,
        confirmBatchId: batchId,
        confirmed: true,
      }),
    );
  };

  test("미리보기는 목록에 없는 결제수단만 한 번씩 알리고 만들지 않는다", async () => {
    const { tools, requests } = setup({ paymentMethods: ["KB Card"] });
    const days = expenses([
      row(1, { paymentMethod: "kb  card" }),
      row(2, { paymentMethod: "새 카드" }),
      row(3, { paymentMethod: " 새  카드 " }),
      row(4, { paymentMethod: null }),
    ]);
    const preview = result(await tools.call("preview_screenshot_import", { days }));
    expect(preview.newPaymentMethods).toEqual(["새 카드"]);
    expect(preview.candidates.map((item: Row) => item.paymentMethodName)).toEqual([
      "kb card",
      "새 카드",
      "새 카드",
      null,
    ]);
    expect(requests.every((request) => request.method === "GET")).toBe(true);
  });

  test("이미 등록된 거래의 결제수단은 새로 만들 이름에 넣지 않는다", async () => {
    const existing = [record(1, { description: "예시 상점 | 예시 카드" })];
    const { tools, added } = setup({ existing });
    const days = expenses([row(1), row(2, { description: "다른 상점", paymentMethod: "새 카드" })]);
    const preview = result(await tools.call("preview_screenshot_import", { days }));
    expect(preview.newPaymentMethods).toEqual(["새 카드"]);
    expect((await submit(tools, days)).submitted).toBe(1);
    expect(added()).toEqual(["새 카드"]);
  });

  test("등록은 필요한 결제수단을 먼저 모두 추가하고 지출마다 그 UUID 를 보낸다", async () => {
    const { tools, requests, posted, added } = setup({ paymentMethods: ["예시 카드"] });
    const days = expenses([
      row(1),
      row(2, { paymentMethod: "새 카드" }),
      row(3, { paymentMethod: "새  카드" }),
      row(4, { paymentMethod: null }),
    ]);
    expect((await submit(tools, days)).submitted).toBe(4);
    expect(added()).toEqual(["예시 카드", "새 카드"]);
    expect(
      requests.filter((item) => item.method === "POST").map((item) => item.url.split("/").at(-1)),
    ).toEqual(["payment-methods", "payment-methods", ...Array(4).fill("expenses")]);
    const second = "66666666-6666-4666-8666-666666666662";
    expect(posted().map((item) => item.body?.paymentMethodUuid)).toEqual([
      CARD,
      second,
      second,
      undefined,
    ]);
    for (const item of posted()) expect(item.body?.description).toBe("예시 상점");
  });

  test("수입의 결제수단은 지금처럼 설명에 붙이고 결제수단으로 만들지 않는다", async () => {
    const days = [
      day({
        expectedTotals: { expense: 0, income: 500 },
        transactions: [row(1, { type: "income", amount: 500, description: "예시 입금" })],
      }),
    ];
    const { tools, posted, added } = setup();
    const preview = result(await tools.call("preview_screenshot_import", { days }));
    expect(preview.newPaymentMethods).toEqual([]);
    expect(preview.candidates[0]).toMatchObject({
      description: "예시 입금 | 예시 카드",
      paymentMethodName: null,
    });
    expect((await submit(tools, days)).submitted).toBe(1);
    expect(added()).toEqual([]);
    expect(posted()[0]!.body).not.toHaveProperty("paymentMethodUuid");
    expect(posted()[0]!.body?.description).toBe("예시 입금 | 예시 카드");
    const stored = record(1, { amount: 500, description: "예시 입금 | 예시 카드" });
    const again = setup({ existingIncomes: [stored] });
    expect(kinds(result(await again.tools.call("preview_screenshot_import", { days })))).toEqual([
      "exact",
    ]);
  });

  test("결제수단 추가가 실패하면 거래를 하나도 보내지 않고 다시 시도할 수 있는 오류로 알린다", async () => {
    for (const [failPaymentMethod, code] of [
      ["network", "ACCOUNTBOOK_NETWORK"],
      [503, "ACCOUNTBOOK_UNAVAILABLE"],
      [403, "ACCOUNTBOOK_FORBIDDEN"],
    ] as const) {
      const { tools, posted } = setup({ failPaymentMethod });
      expect((await submit(tools, [day()])).error.code).toBe(code);
      expect(posted()).toHaveLength(0);
    }
  });

  test("옛 형식으로 메모에 붙여 저장한 거래는 결제수단을 나중에 골랐어도 다시 등록하지 않는다", async () => {
    for (const patch of [
      { paymentMethodName: null },
      { paymentMethodName: "예시 카드" },
      { paymentMethodName: "웹에서 고른 카드" },
    ]) {
      const existing = [record(1, { description: "예시 상점 | 예시 카드", ...patch })];
      const { tools, posted, added } = setup({ existing });
      const days = expenses([row(1)]);
      const preview = result(await tools.call("preview_screenshot_import", { days }));
      expect(preview).toMatchObject({ pendingCount: 0, alreadyRegisteredCount: 1 });
      expect(kinds(preview)).toEqual(["exact"]);
      expect((await submit(tools, days)).submitted).toBe(0);
      expect(posted()).toHaveLength(0);
      expect(added()).toEqual([]);
    }
  });

  test("결제수단 칸이 없는 이전 서버의 응답에서도 옛 형식 거래를 알아본다", async () => {
    const { paymentMethodUuid: _uuid, paymentMethodName: _name, ...old } = record(1, {
      description: "예시 상점 | 예시 카드",
    }) as Row;
    const { tools } = setup({ existing: [old] });
    const preview = result(
      await tools.call("preview_screenshot_import", { days: expenses([row(1)]) }),
    );
    expect(kinds(preview)).toEqual(["exact"]);
  });

  test("옛 형식 기록 하나에 화면 거래 두 건이면 한 건만 이미 등록된 것이다", async () => {
    const { tools, posted } = setup({
      existing: [record(1, { description: "예시 상점 | 예시 카드" })],
    });
    const days = expenses([row(1), row(2)]);
    const preview = result(await tools.call("preview_screenshot_import", { days }));
    expect(kinds(preview)).toEqual(["exact", null]);
    expect((await submit(tools, days)).submitted).toBe(1);
    expect(posted()).toHaveLength(1);
  });

  test("같은 날 같은 금액과 설명으로 카드만 다른 두 건은 각각 등록하고 다시 보내면 0건이다", async () => {
    const existing: Row[] = [];
    const { tools, posted, stored } = setup({ existing });
    const days = expenses([row(1, { paymentMethod: "첫 카드" }), row(2, { paymentMethod: "둘째 카드" })]);
    expect((await submit(tools, days)).submitted).toBe(2);
    existing.push(stored(1, "44444444-4444-4444-8444-444444444442"));
    // 한 건만 남아 있으면 카드가 다른 나머지 한 건은 새 거래다.
    const half = result(await tools.call("preview_screenshot_import", { days }));
    expect(kinds(half)).toEqual([null, "exact"]);
    existing.push(stored(0, "44444444-4444-4444-8444-444444444441"));
    const again = result(await tools.call("preview_screenshot_import", { days }));
    expect(kinds(again)).toEqual(["exact", "exact"]);
    expect(posted()).toHaveLength(2);
  });

  test("결제수단의 표기만 다르면 같은 거래이고 이름이 다르거나 없으면 설명만 같은 거래다", async () => {
    for (const [paymentMethodName, kind] of [
      ["kb card", "exact"],
      ["바꾼 이름", "description-only"],
      [null, "description-only"],
    ]) {
      const { tools } = setup({ existing: [record(1, { paymentMethodName })] });
      const days = expenses([row(1, { paymentMethod: "KB  Card" })]);
      const preview = result(await tools.call("preview_screenshot_import", { days }));
      expect(preview.pendingCount).toBe(0);
      expect(kinds(preview)).toEqual([kind]);
    }
    // 옛 형식의 결제수단 자리도 표기만 다르면 같은 이름이다.
    const { tools } = setup({ existing: [record(1, { description: "예시 상점 | kb card" })] });
    const days = expenses([row(1, { paymentMethod: "KB Card" })]);
    expect(kinds(result(await tools.call("preview_screenshot_import", { days })))).toEqual([
      "exact",
    ]);
  });

  test("화면의 결제수단을 목록의 비슷한 이름으로 고쳐도 옛 형식 거래를 다시 등록하지 않는다", async () => {
    const existing = [record(1, { description: "예시 상점 | 예시 카드 플러스" })];
    const { tools, posted } = setup({ existing, paymentMethods: ["예시 카드"] });
    // 이미 등록된 거래와 같은 카드의 새 거래를 함께 고친 화면이다.
    const days = expenses([row(1), row(2, { description: "다른 상점" })]);
    const preview = result(await tools.call("preview_screenshot_import", { days }));
    expect(kinds(preview)).toEqual(["description-only", null]);
    expect((await submit(tools, days)).submitted).toBe(1);
    expect(posted()[0]!.body?.description).toBe("다른 상점");
  });

  test("옛 형식 기록과 카드가 다른 거래가 함께 있으면 카드가 같은 거래만 이미 등록된 것이다", async () => {
    const existing = [record(1, { description: "예시 상점 | 예시 카드" })];
    const rows = [row(1), row(2, { paymentMethod: "다른 카드" })];
    for (const [transactions, expected] of [
      [rows, ["exact", null]],
      [[...rows].reverse(), [null, "exact"]],
    ] as const) {
      const { tools } = setup({ existing });
      const days = expenses([...transactions]);
      expect(kinds(result(await tools.call("preview_screenshot_import", { days })))).toEqual([
        ...expected,
      ]);
    }
  });

  test("새 형식 기록과 옛 형식 기록이 섞여도 짝을 빼앗기지 않는다", async () => {
    const records = [
      record(1, { description: "예시 상점 | 예시 카드" }),
      record(2, { paymentMethodName: "예시 카드" }),
      record(3, { paymentMethodName: null }),
    ];
    const rows = [
      row(1),
      row(2, { description: "예시 상점 | 예시 카드", paymentMethod: null }),
      row(3, { paymentMethod: null }),
    ];
    for (const transactions of [rows, [...rows].reverse()])
      for (const existing of [records, [...records].reverse()]) {
        const { tools } = setup({ existing });
        const preview = result(
          await tools.call("preview_screenshot_import", { days: expenses(transactions) }),
        );
        expect(kinds(preview)).toEqual(["exact", "exact", "exact"]);
      }
  });

  test("50자를 넘는 결제수단은 요청 없이 입력 오류다", async () => {
    const { tools, requests } = setup();
    const call = (paymentMethod: string) =>
      tools.call("preview_screenshot_import", { days: expenses([row(1, { paymentMethod })]) });
    expect(result(await call("가".repeat(51))).error.code).toBe("ACCOUNTBOOK_INVALID_INPUT");
    expect(requests).toHaveLength(0);
    expect(result(await call("가".repeat(50))).submissionReady).toBe(true);
  });
});
