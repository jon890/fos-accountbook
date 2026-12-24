import { describe, expect, test } from "bun:test";
import { AccountbookClient } from "./client.ts";
import { AccountbookTools } from "./tools.ts";

const FAMILY = "00000000-0000-4000-8000-000000000001";
const CAFE = "00000000-0000-4000-8000-0000000000c1";
const RECORD = "00000000-0000-4000-8000-000000000010";
const BASE = "https://accountbook.example.com/api/v1";
const ROOT = `${BASE}/families/${FAMILY}`;
const NUMBER = "A:lotte:12345678:2026-12-24:1234";
const CANCEL_NUMBER = "C:lotte:66667777:2026-12-24:1005:KRW30000:1234:7b1e0d4c9a22:1";

const purchase = {
  rowIndex: 1,
  kind: "purchase",
  approvalNumber: "12345678",
  date: "2026-12-24",
  time: "13:12",
  amount: 4500,
  foreignAmount: null,
  merchant: "예시카페",
  cardRef: "1234",
  installmentMonths: null,
  firstPaymentMonth: null,
  categoryName: "카페",
  paymentMethodName: "생활비 카드",
  uncertain: false,
};
const input = { familyUuid: FAMILY, cardCompany: "lotte", transactions: [purchase] };

const record = {
  recordType: "expense",
  uuid: RECORD,
  date: "2026-12-22",
  amount: 12000,
  startMonth: null,
  description: "저녁 장보기",
  refundAmount: 0,
  netAmount: 12000,
  createdByImport: false,
  deleted: false,
};
// 설계의 결과 예시와 같은 다섯 줄에 할부와 미리보기의 null 을 더한 것이다.
const answer = {
  familyUuid: FAMILY,
  applied: true,
  newTransactions: [
    {
      rowIndex: 1,
      transactionNumber: NUMBER,
      date: "2026-12-24",
      amount: 4500,
      merchant: "예시카페",
      recordType: "expense",
      uuid: "00000000-0000-4000-8000-000000000011",
      categoryName: "카페",
      categoryDefaulted: false,
      paymentMethodName: "생활비 카드",
      firstPaymentMonth: null,
    },
    {
      rowIndex: 6,
      transactionNumber: "A:lotte:77778888:2026-12-24:1234",
      date: "2026-12-24",
      amount: 600000,
      merchant: "예시가전",
      recordType: "installment",
      uuid: "00000000-0000-4000-8000-000000000016",
      categoryName: null,
      categoryDefaulted: false,
      paymentMethodName: null,
      firstPaymentMonth: "2027-01",
    },
  ],
  alreadyRegistered: [
    {
      rowIndex: 2,
      transactionNumber: "A:lotte:22223333:2026-12-23:1234",
      date: "2026-12-23",
      amount: 12000,
      merchant: "예시마트",
      matchedBy: "linked",
      record,
    },
  ],
  possibleMatches: [
    {
      rowIndex: 3,
      transactionNumber: "A:lotte:44445555:2026-12-23:1234",
      date: "2026-12-23",
      amount: 17000,
      merchant: "예시구독",
      reason: "recurring_scheduled",
      candidates: [],
      scheduled: {
        name: "예시구독",
        date: "2026-12-24",
        amount: 17000,
        awaitingConfirmation: false,
      },
    },
  ],
  cancellations: [
    {
      rowIndex: 4,
      transactionNumber: CANCEL_NUMBER,
      date: "2026-12-24",
      amount: 30000,
      merchant: "예시몰",
      status: "confirm_refund",
      cancelTotal: 30000,
      candidates: [
        { ...record, amount: 50000, netAmount: 50000, createdByImport: true },
        { ...record, recordType: "installment", date: null, startMonth: "2027-01" },
      ],
    },
  ],
  skipped: [
    { rowIndex: 5, date: "2026-12-24", amount: 800000, merchant: "카드 대금", reason: "card_bill" },
    { rowIndex: 7, date: "2026-12-24", amount: null, merchant: "EXAMPLE", reason: "krw_amount_missing" },
  ],
  newPaymentMethods: ["생활비 카드"],
};

const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status });

function setup(respond: () => Response = () => json({ data: answer })) {
  const requests: Array<{ url: string; method: string; body: any }> = [];
  const tools = new AccountbookTools(
    new AccountbookClient(
      { apiBaseUrl: BASE, apiToken: `fab_${"x".repeat(43)}` },
      async (url, init) => {
        requests.push({
          url: String(url),
          method: init?.method ?? "GET",
          body: init?.body ? JSON.parse(String(init.body)) : undefined,
        });
        if (String(url).endsWith("/categories"))
          return json({
            data: [
              { uuid: CAFE, name: "카페", type: "EXPENSE", excludeFromBudget: false },
              { uuid: RECORD, name: "용돈", type: "INCOME", excludeFromBudget: false },
            ],
          });
        return respond();
      },
    ),
  );
  const call = async (name: string, args: unknown) => {
    const response = await tools.call(name, args);
    return {
      failed: "isError" in response,
      body: JSON.parse(response.content[0]!.text),
      text: response.content[0]!.text,
    };
  };
  return { call, requests };
}

describe("미리보기와 등록", () => {
  test("REQ1: 미리보기는 preview 경로로, 등록은 등록 경로로 같은 거래를 보내고 다섯 목록을 그대로 전달한다", async () => {
    const { call, requests } = setup();
    const preview = await call("preview_card_transactions", input);
    const submit = await call("submit_card_transactions", input);
    expect(preview.body).toEqual(answer);
    expect(submit.body).toEqual(answer);
    const posts = requests.filter((request) => request.method === "POST");
    expect(posts.map((request) => request.url)).toEqual([
      `${ROOT}/card-transactions/preview`,
      `${ROOT}/card-transactions`,
    ]);
    const { categoryName: _name, ...line } = purchase;
    expect(posts[0]!.body).toEqual({
      cardCompany: "lotte",
      transactions: [{ ...line, categoryUuid: CAFE }],
    });
    expect(posts[1]!.body).toEqual(posts[0]!.body);
  });

  test("REQ1: 미리보기의 새 거래와 후보는 uuid 가 null 이어도 전달한다", async () => {
    const preview = {
      ...answer,
      applied: false,
      newTransactions: answer.newTransactions.map((item) => ({ ...item, uuid: null })),
      cancellations: answer.cancellations.map((item) => ({
        ...item,
        candidates: [{ ...record, uuid: null }],
      })),
    };
    const { call } = setup(() => json({ data: preview }));
    expect((await call("preview_card_transactions", input)).body).toEqual(preview);
  });

  test("값이 없는 칸을 생략해도 받고, 없는 칸을 지어내지 않는다", async () => {
    const { call, requests } = setup();
    const { rowIndex, kind, date, amount, merchant } = purchase;
    const line = { rowIndex, kind, date, amount, merchant };
    expect(
      (await call("submit_card_transactions", { ...input, transactions: [line] })).failed,
    ).toBe(false);
    // 카테고리 이름이 하나도 없으면 카테고리를 조회하지 않는다.
    expect(requests).toHaveLength(1);
    expect(requests[0]!.body.transactions).toEqual([{ ...line, categoryUuid: null }]);
  });

  test("찾지 못한 이름과 수입 카테고리 이름은 오류 없이 카테고리를 비워 보낸다", async () => {
    const { call, requests } = setup();
    const transactions = ["없는 분류", "용돈", " 카페 ", ""].map((categoryName, index) => ({
      ...purchase,
      rowIndex: index + 1,
      categoryName,
    }));
    expect((await call("submit_card_transactions", { ...input, transactions })).failed).toBe(false);
    expect(
      requests.at(-1)!.body.transactions.map((item: { categoryUuid: string }) => item.categoryUuid),
    ).toEqual([null, null, CAFE, null]);
  });

  test("서버가 새 이유나 상태를 더해도 등록 결과를 버리지 않는다", async () => {
    const changed = {
      ...answer,
      possibleMatches: answer.possibleMatches.map((item) => ({ ...item, reason: "new_reason" })),
    };
    const { call } = setup(() => json({ data: changed }));
    expect((await call("submit_card_transactions", input)).body).toEqual(changed);
  });

  test("서버가 결과에 더한 칸도 지우지 않고 전달한다", async () => {
    const extra = { newField: "새 값" };
    const changed = {
      ...answer,
      ...extra,
      newTransactions: answer.newTransactions.map((item) => ({ ...item, ...extra })),
      alreadyRegistered: answer.alreadyRegistered.map((item) => ({
        ...item,
        ...extra,
        record: { ...item.record, ...extra },
      })),
      possibleMatches: answer.possibleMatches.map((item) => ({
        ...item,
        ...extra,
        scheduled: { ...item.scheduled, ...extra },
      })),
      cancellations: answer.cancellations.map((item) => ({ ...item, ...extra })),
      skipped: answer.skipped.map((item) => ({ ...item, ...extra })),
    };
    const { call } = setup(() => json({ data: changed }));
    expect((await call("submit_card_transactions", input)).body).toEqual(changed);
  });

  test("가족을 생략하면 다른 도구처럼 하나뿐인 가족을 고른다", async () => {
    const urls: string[] = [];
    const tools = new AccountbookTools(
      new AccountbookClient({ apiBaseUrl: BASE, apiToken: `fab_${"x".repeat(43)}` }, async (url) => {
        urls.push(String(url));
        if (String(url).endsWith("/families"))
          return json({ data: [{ uuid: FAMILY, name: "예시 가족" }] });
        return json({ data: answer });
      }),
    );
    const { familyUuid: _family, ...rest } = input;
    const { categoryName: _name, ...line } = purchase;
    const response = await tools.call("submit_card_transactions", { ...rest, transactions: [line] });
    expect(response).not.toHaveProperty("isError");
    expect(urls).toEqual([`${BASE}/families`, `${ROOT}/card-transactions`]);
  });
});

describe("사용자의 답", () => {
  const create = { transactionNumber: NUMBER, action: "create", confirmed: true };
  const link = { ...create, action: "link", recordType: "expense", recordUuid: RECORD };
  const close = { transactionNumber: CANCEL_NUMBER, action: "close", confirmed: true };

  test("REQ4, REQ6: 새로 넣기, 연결, 취소 끝내기의 답을 거래 전체와 함께 보낸다", async () => {
    for (const resolution of [
      create,
      link,
      { ...link, recordType: "installment" },
      close,
      { ...close, recordType: "expense", recordUuid: RECORD },
    ]) {
      const { call, requests } = setup();
      const response = await call("submit_card_transactions", {
        ...input,
        resolutions: [resolution],
      });
      expect(response.failed).toBe(false);
      expect(requests.at(-1)!.body.resolutions).toEqual([resolution]);
      expect(requests.at(-1)!.body.transactions).toHaveLength(1);
    }
  });

  test("REQ4: 확인하지 않은 답과 기록이 빠지거나 남는 답은 요청 없이 거절한다", async () => {
    const { call, requests } = setup();
    for (const [resolution, field] of [
      [{ ...create, confirmed: false }, "resolutions[0].confirmed"],
      [{ transactionNumber: NUMBER, action: "create" }, "resolutions[0].confirmed"],
      [{ ...create, action: "delete" }, "resolutions[0].action"],
      [{ ...create, recordType: "expense", recordUuid: RECORD }, "resolutions[0].recordUuid"],
      [{ ...create, action: "link" }, "resolutions[0].recordUuid"],
      [{ ...close, recordUuid: RECORD }, "resolutions[0].recordUuid"],
      [{ ...link, recordUuid: "없음" }, "resolutions[0].recordUuid"],
    ] as const) {
      const { body } = await call("submit_card_transactions", {
        ...input,
        resolutions: [resolution],
      });
      expect(body.error.code).toBe("ACCOUNTBOOK_INVALID_INPUT");
      expect(body.error.message).toContain(`${field}: `);
    }
    expect(requests).toHaveLength(0);
  });

  test("미리보기는 답을 받지 않는다", async () => {
    const { call, requests } = setup();
    const { body } = await call("preview_card_transactions", { ...input, resolutions: [create] });
    expect(body.error).toMatchObject({
      code: "ACCOUNTBOOK_INVALID_INPUT",
      message: "입력: 쓸 수 없는 칸이 있습니다(resolutions)",
    });
    expect(requests).toHaveLength(0);
  });
});

describe("입력 검사", () => {
  test("REQ8: 네 자리보다 긴 카드 구분값은 거절하고 오류에 그 값을 싣지 않는다", async () => {
    const { call, requests } = setup();
    for (const cardRef of ["1111222233334444", "12345", "123", "12a4"]) {
      for (const name of ["preview_card_transactions", "submit_card_transactions"]) {
        const response = await call(name, { ...input, transactions: [{ ...purchase, cardRef }] });
        expect(response.body.error.code).toBe("ACCOUNTBOOK_INVALID_INPUT");
        expect(response.body.error.message).toStartWith("transactions[0].cardRef: ");
        expect(response.text).not.toContain(cardRef);
      }
    }
    expect(requests).toHaveLength(0);
  });

  test("칸의 규칙을 어기면 요청 전체를 보내지 않고 어긴 칸을 알린다", async () => {
    const { call, requests } = setup();
    for (const [change, field] of [
      [{ rowIndex: 0 }, "rowIndex"],
      [{ kind: "refund" }, "kind"],
      [{ approvalNumber: "123" }, "approvalNumber"],
      [{ approvalNumber: "1234-5678" }, "approvalNumber"],
      [{ date: "2026-02-30" }, "date"],
      [{ date: "2026-12-24T12:00:00" }, "date"],
      [{ time: "24:00" }, "time"],
      [{ time: "13:12:00" }, "time"],
      [{ amount: 0 }, "amount"],
      [{ amount: -4500 }, "amount"],
      [{ amount: 4500.5 }, "amount"],
      [{ amount: 10_000_000_000 }, "amount"],
      [{ amount: undefined }, "amount"],
      [{ amount: 2, installmentMonths: 3 }, "amount"],
      [{ foreignAmount: { currency: "usd", amount: 1 } }, "foreignAmount.currency"],
      [{ foreignAmount: { currency: "USD", amount: 1.2345 } }, "foreignAmount.amount"],
      [{ foreignAmount: { currency: "USD", amount: 0 } }, "foreignAmount.amount"],
      [{ merchant: "  " }, "merchant"],
      [{ merchant: "가".repeat(201) }, "merchant"],
      [{ installmentMonths: 1 }, "installmentMonths"],
      [{ installmentMonths: 61 }, "installmentMonths"],
      [{ firstPaymentMonth: "2027-01" }, "firstPaymentMonth"],
      [{ installmentMonths: 3, firstPaymentMonth: "2027-13" }, "firstPaymentMonth"],
      [{ paymentMethodName: "가".repeat(51) }, "paymentMethodName"],
      [{ uncertain: "yes" }, "uncertain"],
    ] as const) {
      const { body } = await call("submit_card_transactions", {
        ...input,
        transactions: [purchase, Object.assign({ ...purchase, rowIndex: 2 }, change)],
      });
      expect(body.error.code).toBe("ACCOUNTBOOK_INVALID_INPUT");
      expect(body.error.message).toContain(`transactions[1].${field}: `);
    }
    for (const change of [
      { cardCompany: "롯데" },
      { transactions: [] },
      { transactions: [purchase, purchase] },
      { transactions: Array.from({ length: 101 }, (_, i) => ({ ...purchase, rowIndex: i + 1 })) },
    ]) {
      const { body } = await call("submit_card_transactions", { ...input, ...change });
      expect(body.error.code).toBe("ACCOUNTBOOK_INVALID_INPUT");
      expect(body.error.message).toStartWith(`${Object.keys(change)[0]}: `);
    }
    expect(requests).toHaveLength(0);
  });

  test("REQ5: 할부의 총액, 개월 수, 첫 결제 월과 카드 대금을 그대로 보낸다", async () => {
    const { call, requests } = setup();
    const installment = {
      ...purchase,
      amount: 600000,
      installmentMonths: 3,
      firstPaymentMonth: "2027-01",
    };
    const bill = { ...purchase, rowIndex: 2, kind: "card_bill", amount: 800000 };
    await call("submit_card_transactions", { ...input, transactions: [installment, bill] });
    expect(requests.at(-1)!.body.transactions).toMatchObject([
      { amount: 600000, installmentMonths: 3, firstPaymentMonth: "2027-01" },
      { kind: "card_bill", amount: 800000 },
    ]);
  });

  test("해외 결제의 현지 금액과 원화가 없는 줄, 가려진 카드 번호를 그대로 보낸다", async () => {
    const { call, requests } = setup();
    const line = {
      ...purchase,
      amount: null,
      foreignAmount: { currency: "USD", amount: 9_999_999_999.999 },
      cardRef: "**34",
    };
    await call("submit_card_transactions", { ...input, transactions: [line] });
    expect(requests.at(-1)!.body.transactions[0]).toMatchObject({
      amount: null,
      foreignAmount: line.foreignAmount,
      cardRef: "**34",
    });
  });
});

describe("실패", () => {
  const offline = () => {
    throw new Error("연결 끊김");
  };

  test("등록의 응답을 받지 못하면 결과를 모른다고 하고 같은 입력을 다시 보내라고 안내한다", async () => {
    for (const respond of [
      offline,
      () => json({}, 500),
      () => json({}, 502),
      () => new Response("깨진 응답"),
      () => json({ data: { applied: true } }),
    ]) {
      const { body } = await setup(respond).call("submit_card_transactions", input);
      expect(body.error.code).toBe("ACCOUNTBOOK_OUTCOME_UNKNOWN");
      expect(body.error.message).toContain("같은 입력을 그대로 다시 보내 주세요");
    }
  });

  test("미리보기의 실패는 결과를 모르는 것으로 알리지 않는다", async () => {
    for (const [respond, code] of [
      [offline, "ACCOUNTBOOK_NETWORK"],
      [() => json({}, 500), "ACCOUNTBOOK_UNAVAILABLE"],
      [() => new Response("깨진 응답"), "ACCOUNTBOOK_INVALID_RESPONSE"],
      [() => json({ data: { applied: false } }), "ACCOUNTBOOK_INVALID_RESPONSE"],
    ] as const) {
      const { body } = await setup(respond).call("preview_card_transactions", input);
      expect(body.error.code).toBe(code);
    }
  });

  test("등록을 보내기 전 카테고리 조회가 실패하면 저장하지 않은 것이 확실하다", async () => {
    let posts = 0;
    const tools = new AccountbookTools(
      new AccountbookClient(
        { apiBaseUrl: BASE, apiToken: `fab_${"x".repeat(43)}` },
        async (_url, init) => {
          if (init?.method === "POST") posts++;
          return json({}, 503);
        },
      ),
    );
    const response = await tools.call("submit_card_transactions", input);
    expect(JSON.parse(response.content[0]!.text).error.code).toBe("ACCOUNTBOOK_UNAVAILABLE");
    expect(posts).toBe(0);
  });

  test("다른 요청과 겹쳐 저장되지 않으면 같은 입력으로 다시 부르라고 안내한다", async () => {
    const { body } = await setup(() => json({ code: "CI001", message: "겹침" }, 409)).call(
      "submit_card_transactions",
      input,
    );
    expect(body.error.code).toBe("ACCOUNTBOOK_CARD_TRANSACTION_CONFLICT");
    expect(body.error.message).toContain("같은 입력을 그대로 다시 보내 주세요");
  });

  test("서버가 거절한 칸과 규칙은 전하고, 다른 400 의 글은 전하지 않는다", async () => {
    const reason = "date: 오늘보다 뒤일 수 없습니다";
    for (const name of ["preview_card_transactions", "submit_card_transactions"]) {
      const rejected = await setup(() => json({ code: "C001", message: reason }, 400)).call(name, input);
      expect(rejected.body.error).toEqual({ code: "ACCOUNTBOOK_BAD_REQUEST", message: reason });
      const other = await setup(() => json({ message: "원문 1111222233334444" }, 400)).call(name, input);
      expect(other.body.error.code).toBe("ACCOUNTBOOK_BAD_REQUEST");
      expect(other.text).not.toContain("1111222233334444");
    }
  });

  test("권한이 없으면 저장과 관계없는 권한 오류로 답한다", async () => {
    const { body } = await setup(() => json({}, 403)).call("submit_card_transactions", input);
    expect(body.error.code).toBe("ACCOUNTBOOK_FORBIDDEN");
  });
});
