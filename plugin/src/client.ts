import { z } from "zod";

export type FetchLike = (input: string | URL | Request, init?: RequestInit) => Promise<Response>;

export const namedItemsSchema = z.array(z.object({ uuid: z.string().min(1), name: z.string() }));
export const recordIdentitySchema = z.object({ uuid: z.string().min(1) }).passthrough();
export const transactionSchema = recordIdentitySchema.extend({
  amount: z
    .union([z.number().finite(), z.string().regex(/^\d+(?:\.\d{1,2})?$/)])
    .refine((value) => Number(value) > 0),
  description: z.string().nullable(),
  date: z.string().regex(/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d+)?$/),
});
const refundableAmount = z.union([
  z.number().finite().min(0),
  z.string().regex(/^\d+(?:\.\d{1,2})?$/),
]);
// amount 는 결제 금액, netAmount 는 환급액을 뺀 실부담액이다.
// 환급과 결제수단 칸이 없던 백엔드로 되돌려도 동작하도록, 없는 칸은 환급과 결제수단이 없는 지출로 채운다.
export const expenseSchema = transactionSchema
  .extend({
    refundAmount: refundableAmount.default(0),
    refundedOn: z.iso.date().nullable().default(null),
    netAmount: refundableAmount.optional(),
    paymentMethodUuid: z.string().min(1).nullable().default(null),
    paymentMethodName: z.string().nullable().default(null),
  })
  .transform((item) => ({ ...item, netAmount: item.netAmount ?? item.amount }));
const pageOf = <T extends z.ZodType>(item: T) =>
  z
    .object({
      items: z.array(item),
      totalPages: z.number().int().min(0).max(10_000),
      totalElements: z.number().int().min(0),
      currentPage: z.number().int().min(0),
    })
    .passthrough();
export const transactionPageSchema = pageOf(transactionSchema);
export const expensePageSchema = pageOf(expenseSchema);

export function responseData<T>(response: unknown, schema: z.ZodType<T>): T {
  const parsed = z.object({ data: schema }).safeParse(response);
  if (!parsed.success) throw new AccountbookError("ACCOUNTBOOK_INVALID_RESPONSE");
  return parsed.data.data;
}

export function configuredValue(value: string | undefined): string | undefined {
  const trimmed = value?.trim();
  return !trimmed || trimmed.startsWith("${") ? undefined : trimmed;
}

const messages = {
  ACCOUNTBOOK_OUTPUT_UNAVAILABLE:
    "가계부 결과 파일을 저장할 수 없습니다. 실행 환경의 출력 디렉터리를 확인해 주세요.",
  ACCOUNTBOOK_UNAUTHORIZED:
    "가계부 설정에서 연동 토큰을 다시 발급해 fos-assistant 에 등록해 주세요",
  ACCOUNTBOOK_FORBIDDEN: "이 가족 또는 요청에 접근할 권한이 없습니다.",
  ACCOUNTBOOK_NOT_FOUND: "대상 기록을 찾을 수 없습니다. 최근 내역을 다시 조회해 주세요.",
  ACCOUNTBOOK_BAD_REQUEST: "요청 값을 확인해 주세요.",
  ACCOUNTBOOK_GOAL_CHANGED: "그 사이 목표가 바뀌었어요. 그 달 목표를 다시 조회해 주세요.",
  ACCOUNTBOOK_GOAL_CATEGORY_CHANGED: "보낸 카테고리가 현재 목록과 다릅니다. 카테고리를 다시 조회해 주세요.",
  ACCOUNTBOOK_GOAL_MONTH_NOT_EDITABLE: "이번 달과 다음 달의 목표만 정할 수 있습니다.",
  ACCOUNTBOOK_GOAL_CATEGORY_EXCLUDED: "예산에서 제외한 카테고리라 목표를 정할 수 없어요.",
  ACCOUNTBOOK_CARD_TRANSACTION_CONFLICT:
    "같은 카드 거래를 다른 요청이 먼저 저장해 이번 요청은 저장하지 않았습니다. 같은 입력을 그대로 다시 보내 주세요.",
  ACCOUNTBOOK_UNAVAILABLE: "가계부 서버가 응답하지 않습니다. 잠시 뒤 조회해 주세요.",
  ACCOUNTBOOK_NETWORK: "가계부 서버에 연결하지 못했습니다. 잠시 뒤 다시 조회해 주세요.",
  ACCOUNTBOOK_OUTCOME_UNKNOWN:
    "가계부 변경 결과를 확인할 수 없습니다. 등록·수정·삭제를 다시 보내기 전에 내역을 조회해 주세요.",
  ACCOUNTBOOK_INVALID_RESPONSE:
    "가계부 응답 형식을 확인할 수 없습니다. 변경 요청을 반복하지 말고 내역을 조회해 주세요.",
  ACCOUNTBOOK_CONFIG: "가계부 API 주소와 연동 토큰 설정을 확인해 주세요.",
} as const;

export class AccountbookError extends Error {
  constructor(
    public readonly code: keyof typeof messages,
    public readonly status?: number,
    message: string = messages[code],
  ) {
    super(message);
  }
}

export function safeError(error: unknown): { code: string; message: string } {
  if (error instanceof AccountbookError) return { code: error.code, message: error.message };
  return {
    code: "ACCOUNTBOOK_INTERNAL",
    message: "가계부 요청을 처리하지 못했습니다. 요청 내용을 확인해 주세요.",
  };
}

function validConfig(config: { apiBaseUrl: string; apiToken: string }) {
  let url: URL;
  try {
    url = new URL(config.apiBaseUrl);
  } catch {
    return undefined;
  }
  if (
    url.protocol !== "https:" ||
    url.username ||
    url.password ||
    url.search ||
    url.hash ||
    !/^\/.*api\/v1\/?$/.test(url.pathname) ||
    !/^fab_[A-Za-z0-9_-]{43}$/.test(config.apiToken)
  )
    return undefined;
  return { baseUrl: url.href.replace(/\/+$/, ""), token: config.apiToken };
}

type ResponseOptions = {
  parse: (text: string) => unknown;
  errorFrom?: (status: number, body: unknown) => AccountbookError | undefined;
  /** 다시 보내도 결과가 같은 쓰기. 실패를 결과 불명이 아니라 다시 시도할 수 있는 오류로 알린다. */
  repeatable?: boolean;
  /** POST 로 보내는 조회. 저장하는 것이 없으므로 실패를 결과 불명으로 알리지 않는다. */
  readOnly?: boolean;
};
export const repeatableWriteOptions: ResponseOptions = {
  parse: (text) => JSON.parse(text),
  repeatable: true,
};

// 400 의 다른 이유는 입력 설명으로 고칠 수 있지만, 환급액 상한은 저장된 결제 금액이나 환급액을 알아야 고칠 수 있다.
export const expenseWriteOptions: ResponseOptions = {
  parse: (text) => JSON.parse(text),
  errorFrom: (status, body) =>
    status === 400 && z.object({ code: z.literal("E005") }).safeParse(body).success
      ? new AccountbookError(
          "ACCOUNTBOOK_BAD_REQUEST",
          status,
          "환급액은 결제 금액보다 클 수 없습니다",
        )
      : undefined,
};

// 이미 기록한 달과 지금 확인할 수 없는 달은 입력을 고쳐 풀 수 없어 이유를 알린다.
export const confirmRecurringExpenseOptions: ResponseOptions = {
  parse: (text) => JSON.parse(text),
  errorFrom: (status, body) => {
    const code = z.object({ code: z.string() }).safeParse(body).data?.code;
    const message =
      status === 409 && code === "RE003"
        ? "이미 기록한 달입니다. 예정한 달의 전달 1일부터 지출을 끝까지 조회해 이번 납부의 기록이 있으면 새로 등록하지 마세요. 기록을 지운 달은 다시 확인할 수 없으니 일반 지출로 적을지 확인해 주세요."
        : status === 400 && code === "RE004"
          ? "지금 확인할 수 없는 달입니다. 반복지출 목록에서 확인 대기를 다시 조회해 주세요."
          : undefined;
    return message ? new AccountbookError("ACCOUNTBOOK_BAD_REQUEST", status, message) : undefined;
  },
};

export class AccountbookClient {
  // 설정 오류는 서버 시작을 막지 않고 도구 호출에서 돌려준다. 연결 값 없이 띄운 서버도
  // initialize 와 tools/list 에는 답해야 하기 때문이다. 환경 값은 프로세스 동안 바뀌지 않으므로
  // 검증은 생성할 때 한 번만 한다.
  private readonly config?: { baseUrl: string; token: string };
  constructor(
    config: { apiBaseUrl: string; apiToken: string },
    private readonly fetchImpl: FetchLike = fetch,
  ) {
    this.config = validConfig(config);
  }

  async request<T>(path: string, method = "GET", body?: unknown, options?: ResponseOptions): Promise<T> {
    if (!this.config) throw new AccountbookError("ACCOUNTBOOK_CONFIG");
    const { baseUrl, token } = this.config;
    // Do not follow redirects: a connector credential belongs to this origin only.
    // A change request that failed after it may have been sent is not a plain failure;
    // fos-assistant records it as outcome_unknown so nobody retries a write that went through.
    const write = method !== "GET" && !options?.repeatable && !options?.readOnly;
    let response: Response;
    try {
      response = await this.fetchImpl(`${baseUrl}${path}`, {
        method,
        redirect: "error",
        signal: AbortSignal.timeout(15_000),
        headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
        ...(body === undefined ? {} : { body: JSON.stringify(body) }),
      });
    } catch {
      throw new AccountbookError(write ? "ACCOUNTBOOK_OUTCOME_UNKNOWN" : "ACCOUNTBOOK_NETWORK");
    }
    if (!response.ok) {
      if (options?.errorFrom && (response.status === 400 || response.status === 409)) {
        const payload = await response.text().then(options.parse).catch(() => undefined);
        const mapped = options.errorFrom(response.status, payload);
        if (mapped) throw mapped;
      }
      const code =
        response.status === 401
          ? "ACCOUNTBOOK_UNAUTHORIZED"
          : response.status === 403
            ? "ACCOUNTBOOK_FORBIDDEN"
            : response.status === 404
              ? "ACCOUNTBOOK_NOT_FOUND"
              : response.status < 500
                ? "ACCOUNTBOOK_BAD_REQUEST"
                : write
                  ? "ACCOUNTBOOK_OUTCOME_UNKNOWN"
                  : "ACCOUNTBOOK_UNAVAILABLE";
      throw new AccountbookError(code, response.status);
    }
    if (response.status === 204) return undefined as T;
    try {
      return (options ? options.parse(await response.text()) : await response.json()) as T;
    } catch {
      throw new AccountbookError(
        write ? "ACCOUNTBOOK_OUTCOME_UNKNOWN" : "ACCOUNTBOOK_INVALID_RESPONSE",
      );
    }
  }
}
