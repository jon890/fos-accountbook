import { z } from "zod";
import { type AccountbookClient, AccountbookError, responseData } from "./client.ts";
import { paymentMethodNameSchema } from "./payment-methods.ts";
import { toolDescription } from "./tool-metadata.ts";

// 입력과 결과의 꼴은 docs/features/card-transaction-import/design.md 의 「API」 가 정한다. 비서가 이 꼴에 맞춰 부르므로 칸의 이름을 바꾸지 않는다.
// 오늘 날짜로 정해지는 상한과 거래 번호를 아는 쪽이 볼 규칙(답의 대상과 종류)은 가계부 서버가 검사한다.
const uuid = z.string().uuid();
const day = z.iso.date();
const month = z.string().regex(/^\d{4}-(0[1-9]|1[0-2])$/);
const recordType = z.enum(["expense", "installment"]);

const transactionInput = z
  .strictObject({
    rowIndex: z.number().int().min(1).max(2_147_483_647),
    kind: z.enum(["purchase", "cancellation", "card_bill"]),
    approvalNumber: z
      .string()
      .regex(/^[A-Za-z0-9]{4,12}$/)
      .nullish(),
    date: day,
    time: z
      .string()
      .regex(/^([01]\d|2[0-3]):[0-5]\d$/)
      .nullish(),
    amount: z.number().int().min(1).max(9_999_999_999).nullable(),
    foreignAmount: z
      .strictObject({
        currency: z.string().regex(/^[A-Z]{3}$/),
        amount: z
          .number()
          .positive()
          .max(9_999_999_999.999)
          .refine((value) => Number(value.toFixed(3)) === value),
      })
      .nullish(),
    merchant: z.string().refine((value) => {
      const length = [...value.trim()].length;
      return length >= 1 && length <= 200;
    }),
    cardRef: z
      .string()
      .regex(/^[0-9*]{4}$/)
      .nullish(),
    installmentMonths: z.number().int().min(2).max(60).nullish(),
    firstPaymentMonth: month.nullish(),
    categoryName: z.string().nullish(),
    paymentMethodName: paymentMethodNameSchema.nullish(),
    uncertain: z.boolean().nullish(),
  })
  .refine((line) => line.firstPaymentMonth == null || line.installmentMonths != null, {
    path: ["firstPaymentMonth"],
  })
  .refine(
    (line) =>
      line.amount === null ||
      line.installmentMonths == null ||
      line.amount >= line.installmentMonths,
    { path: ["amount"] },
  );

const resolutionInput = z
  .strictObject({
    transactionNumber: z.string().min(1).max(100),
    action: z.enum(["create", "link", "close"]),
    recordType: recordType.nullish(),
    recordUuid: uuid.nullish(),
    confirmed: z.literal(true),
  })
  .refine(
    ({ action, recordType, recordUuid }) =>
      (recordType == null) === (recordUuid == null) &&
      (action !== "link" || recordUuid != null) &&
      (action !== "create" || recordUuid == null),
    { path: ["recordUuid"] },
  );

const importShape = {
  familyUuid: uuid.optional(),
  cardCompany: z.enum([
    "lotte",
    "shinhan",
    "samsung",
    "hyundai",
    "kb",
    "hana",
    "woori",
    "bc",
    "nh",
    "ibk",
    "kakaobank",
    "tossbank",
    "kbank",
  ]),
  transactions: z
    .array(transactionInput)
    .min(1)
    .max(100)
    .refine((lines) => new Set(lines.map((line) => line.rowIndex)).size === lines.length),
};

export const cardTransactionToolDefinitions = {
  preview_card_transactions: {
    description: toolDescription("preview_card_transactions"),
    schema: z.strictObject(importShape),
  },
  submit_card_transactions: {
    description: toolDescription("submit_card_transactions"),
    schema: z.strictObject({ ...importShape, resolutions: z.array(resolutionInput).optional() }),
  },
};

type PreviewArgs = z.infer<typeof cardTransactionToolDefinitions.preview_card_transactions.schema>;
type SubmitArgs = z.infer<typeof cardTransactionToolDefinitions.submit_card_transactions.schema>;
type Category = { uuid: string; name: string; type: string };

const inputRules: Record<string, string> = {
  familyUuid: "UUID 형식이어야 합니다",
  cardCompany: `${importShape.cardCompany.options.join(", ")} 가운데 하나여야 합니다`,
  transactions: "1~100건이고 rowIndex 가 서로 달라야 합니다",
  "transactions.rowIndex": "1 이상의 정수여야 합니다",
  "transactions.kind": "purchase, cancellation, card_bill 가운데 하나여야 합니다",
  "transactions.approvalNumber": "영문과 숫자 4~12자이거나 null 이어야 합니다",
  "transactions.date": "YYYY-MM-DD 형식의 있는 날짜여야 합니다",
  "transactions.time": "HH:mm 형식이거나 null 이어야 합니다",
  "transactions.amount":
    "1~9,999,999,999 의 정수여야 하고 할부면 개월 수 이상이어야 합니다. 화면에 원화가 없으면 null 을 보냅니다",
  "transactions.foreignAmount": "currency 와 amount 를 함께 보내거나 null 이어야 합니다",
  "transactions.foreignAmount.currency": "대문자 세 글자여야 합니다",
  "transactions.foreignAmount.amount":
    "소수점 아래 3자리까지의 양수이고 9,999,999,999.999 이하여야 합니다",
  "transactions.merchant": "1~200자여야 합니다",
  "transactions.cardRef": "카드 번호 끝 네 자리만 숫자나 * 로 보내거나 null 이어야 합니다",
  "transactions.installmentMonths": "2~60 의 정수이거나 일시불이면 null 이어야 합니다",
  "transactions.firstPaymentMonth": "YYYY-MM 형식이고 할부에만 쓸 수 있습니다",
  "transactions.categoryName": "카테고리 이름이거나 null 이어야 합니다",
  "transactions.paymentMethodName": "1~50자이거나 null 이어야 합니다",
  "transactions.uncertain": "true 나 false 여야 합니다",
  resolutions: "답의 목록이어야 합니다",
  "resolutions.transactionNumber": "결과로 받은 거래 번호를 그대로 보내야 합니다",
  "resolutions.action": "create, link, close 가운데 하나여야 합니다",
  "resolutions.recordType": "expense 나 installment 여야 합니다",
  "resolutions.recordUuid":
    "recordType 과 함께 보내는 UUID 여야 합니다. link 에는 필수이고 create 에는 쓰지 않습니다",
  "resolutions.confirmed": "사용자가 답했을 때만 true 로 보냅니다",
};

/** 어긴 칸과 규칙만 알린다. 카드 번호나 승인번호를 잘못 넣었을 수 있어 받은 값은 싣지 않는다. */
export function cardInputMessage(error: z.ZodError): string {
  const messages = error.issues.map((issue) => {
    let field = "";
    for (const key of issue.path)
      field += typeof key === "number" ? `[${key}]` : `${field && "."}${String(key)}`;
    if (issue.code === "unrecognized_keys")
      return `${field || "입력"}: 쓸 수 없는 칸이 있습니다(${issue.keys.join(", ")})`;
    const rule = inputRules[field.replace(/\[\d+\]/g, "")];
    return `${field || "입력"}: ${rule ?? "형식이 올바르지 않습니다"}`;
  });
  const shown = [...new Set(messages)].slice(0, 5);
  return shown.join(" / ");
}

// BigDecimal 금액은 숫자나 숫자 문자열로 올 수 있다.
const won = z
  .union([z.number(), z.string().regex(/^\d+(?:\.\d+)?$/)])
  .transform(Number)
  .pipe(z.number().finite().min(0));
const line = {
  rowIndex: z.number().int(),
  transactionNumber: z.string(),
  date: day,
  amount: won,
  merchant: z.string(),
};
const recordSchema = z.looseObject({
  recordType: z.string(),
  uuid: z.string().nullable(),
  date: day.nullable(),
  amount: won,
  startMonth: z.string().nullable(),
  description: z.string().nullable(),
  refundAmount: won,
  netAmount: won,
  createdByImport: z.boolean(),
  deleted: z.boolean(),
});
// 이유와 상태의 값은 서버가 정한다. 등록을 마친 뒤 모르는 값 하나 때문에 결과 전체를 버리지 않도록 문자열로 받는다.
// 서버가 더한 칸도 지우지 않고 그대로 전달한다.
const resultSchema = z.looseObject({
  familyUuid: z.string(),
  applied: z.boolean(),
  newTransactions: z.array(
    z.looseObject({
      ...line,
      recordType: z.string(),
      uuid: z.string().nullable(),
      categoryName: z.string().nullable(),
      categoryDefaulted: z.boolean(),
      paymentMethodName: z.string().nullable(),
      firstPaymentMonth: z.string().nullable(),
    }),
  ),
  alreadyRegistered: z.array(z.looseObject({ ...line, matchedBy: z.string(), record: recordSchema })),
  possibleMatches: z.array(
    z.looseObject({
      ...line,
      reason: z.string(),
      candidates: z.array(recordSchema),
      scheduled: z
        .looseObject({
          name: z.string(),
          date: day,
          amount: won,
          awaitingConfirmation: z.boolean(),
        })
        .nullable(),
    }),
  ),
  cancellations: z.array(
    z.looseObject({
      ...line,
      status: z.string(),
      cancelTotal: won,
      candidates: z.array(recordSchema),
    }),
  ),
  skipped: z.array(
    z.looseObject({
      rowIndex: line.rowIndex,
      date: day,
      amount: won.nullable(),
      merchant: line.merchant,
      reason: z.string(),
    }),
  ),
  newPaymentMethods: z.array(z.string()),
});

const responseOptions = {
  parse: (text: string): unknown => JSON.parse(text),
  errorFrom: (status: number, body: unknown) => {
    const error = z.object({ code: z.string(), message: z.string() }).safeParse(body).data;
    if (status === 409 && error?.code === "CI001")
      return new AccountbookError("ACCOUNTBOOK_CARD_TRANSACTION_CONFLICT", status);
    // 서버의 입력 오류에는 칸 이름과 규칙만 있고 받은 값은 없다.
    if (status === 400 && error?.code === "C001")
      return new AccountbookError("ACCOUNTBOOK_BAD_REQUEST", status, error.message);
  },
};

const OUTCOME_UNKNOWN_MESSAGE =
  "카드 거래 등록의 응답을 받지 못해 저장됐는지 알 수 없습니다. 같은 입력을 그대로 다시 보내 주세요. 이미 저장된 거래는 alreadyRegistered 로 나오고 두 번 저장되지 않습니다.";

async function requestBody(args: PreviewArgs, loadCategories: () => Promise<Category[]>) {
  const names = args.transactions.some((item) => item.categoryName?.trim());
  const expenses = names
    ? (await loadCategories()).filter((category) => category.type === "EXPENSE")
    : [];
  return {
    cardCompany: args.cardCompany,
    transactions: args.transactions.map(({ categoryName, ...item }) => {
      const matched = expenses.filter((category) => category.name === categoryName?.trim());
      // 찾지 못한 이름은 서버가 기본 카테고리로 넣고 categoryDefaulted 로 알린다.
      return { ...item, categoryUuid: matched.length === 1 ? matched[0]!.uuid : null };
    }),
  };
}

export async function previewCardTransactions(
  client: AccountbookClient,
  root: string,
  args: PreviewArgs,
  loadCategories: () => Promise<Category[]>,
) {
  const body = await requestBody(args, loadCategories);
  return responseData(
    await client.request(`${root}/card-transactions/preview`, "POST", body, {
      ...responseOptions,
      readOnly: true,
    }),
    resultSchema,
  );
}

export async function submitCardTransactions(
  client: AccountbookClient,
  root: string,
  args: SubmitArgs,
  loadCategories: () => Promise<Category[]>,
) {
  const body = {
    ...(await requestBody(args, loadCategories)),
    ...(args.resolutions ? { resolutions: args.resolutions } : {}),
  };
  try {
    return responseData(
      await client.request(`${root}/card-transactions`, "POST", body, responseOptions),
      resultSchema,
    );
  } catch (error) {
    // 읽을 수 없는 2xx 응답도 저장은 됐을 수 있다.
    if (
      error instanceof AccountbookError &&
      ["ACCOUNTBOOK_OUTCOME_UNKNOWN", "ACCOUNTBOOK_INVALID_RESPONSE"].includes(error.code)
    )
      throw new AccountbookError(
        "ACCOUNTBOOK_OUTCOME_UNKNOWN",
        error.status,
        OUTCOME_UNKNOWN_MESSAGE,
      );
    throw error;
  }
}
