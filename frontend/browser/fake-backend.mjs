import { createServer } from "node:http";
import { BACKEND_PORT, FAMILY_UUID, SECOND_FAMILY_UUID, USER_UUID } from "./settings.ts";

const createdAt = "2026-01-01T00:00:00.000Z";
const unhandledRequests = [];
const createdTransactions = [];
const transactionRequestSizes = [];
let categoriesAreEmpty = false;
let nextExpenseUpdateIsRejected = false;
let transactionsAreEmpty = false;
let transactionTotalElements = null;
let categorySummaryIsEmpty = false;
let notificationsAreHeld = false;
let extraNotificationCount = 0;
let notificationHold;
let budgetIsConfigured = true;
let recurringIncomeNotificationIsShown = false;
const refreshedAccessToken = "browser-test-refreshed-access-token";
let authRefreshStatus = null;
let authRefreshRequests = 0;
let families = [];
let defaultFamilyUuid = FAMILY_UUID;
const responseDelays = new Map();

const family = {
  uuid: FAMILY_UUID,
  name: "브라우저 테스트 가족",
  monthlyBudget: 3000000,
  createdAt,
  updatedAt: createdAt,
  memberCount: 2,
  expenseCount: 12,
  categoryCount: 4,
};

const secondFamily = { ...family, uuid: SECOND_FAMILY_UUID, name: "두 번째 가족" };
families = [family];

const categories = [
  {
    uuid: "33333333-3333-4333-8333-333333333331",
    familyUuid: FAMILY_UUID,
    type: "EXPENSE",
    name: "식비",
    icon: "🍽️",
    color: "oklch(0.560 0.140 35)",
    excludeFromBudget: false,
    createdAt,
    updatedAt: createdAt,
  },
  {
    uuid: "33333333-3333-4333-8333-333333333332",
    familyUuid: FAMILY_UUID,
    type: "EXPENSE",
    name: "교통",
    icon: "🚌",
    color: "oklch(0.540 0.130 230)",
    excludeFromBudget: true,
    createdAt,
    updatedAt: createdAt,
  },
  {
    uuid: "33333333-3333-4333-8333-333333333333",
    familyUuid: FAMILY_UUID,
    type: "EXPENSE",
    name: "생활",
    icon: "🏠",
    color: "oklch(0.510 0.110 188)",
    excludeFromBudget: false,
    createdAt,
    updatedAt: createdAt,
  },
  {
    uuid: "33333333-3333-4333-8333-333333333334",
    familyUuid: FAMILY_UUID,
    type: "INCOME",
    name: "급여",
    icon: "💰",
    color: "oklch(0.650 0.140 145)",
    excludeFromBudget: false,
    createdAt,
    updatedAt: createdAt,
  },
];

function getCategory(type, name) {
  const category = categories.find(
    (candidate) => candidate.type === type && candidate.name === name,
  );

  if (!category) {
    throw new Error(`Missing ${type} category fixture: ${name}`);
  }

  return category;
}

const foodExpenseCategory = getCategory("EXPENSE", "식비");
const livingExpenseCategory = getCategory("EXPENSE", "생활");
const salaryIncomeCategory = getCategory("INCOME", "급여");

const notifications = [
  {
    notificationUuid: "44444444-4444-4444-8444-444444444441",
    familyUuid: FAMILY_UUID,
    userUuid: null,
    type: "BUDGET_80_EXCEEDED",
    typeDisplayName: "예산 경고",
    title: "식비 예산이 80%를 넘었습니다",
    message: "이번 달 식비를 확인해 주세요.",
    referenceUuid: null,
    referenceType: null,
    yearMonth: "2026-01",
    isRead: false,
    createdAt,
  },
  {
    notificationUuid: "44444444-4444-4444-8444-444444444442",
    familyUuid: FAMILY_UUID,
    userUuid: null,
    type: "BUDGET_50_EXCEEDED",
    typeDisplayName: "예산 안내",
    title: "교통비 예산 사용 현황",
    message: "교통비 예산의 절반을 사용했습니다.",
    referenceUuid: null,
    referenceType: null,
    yearMonth: "2026-01",
    isRead: true,
    createdAt,
  },
];

const members = [
  {
    userUuid: USER_UUID,
    name: "민지",
    email: "minji@example.com",
    image: null,
    role: "OWNER",
    joinedAt: createdAt,
  },
];

const transactions = {
  expenses: [{
    uuid: "55555555-5555-4555-9555-555555555551",
    familyUuid: FAMILY_UUID,
    userUuid: members[0].userUuid,
    categoryUuid: foodExpenseCategory.uuid,
    category: null,
    amount: 12500,
    description: "점심 식사",
    date: "2026-10-01T12:30:00.000Z",
    excludeFromBudget: true,
    createdAt,
    updatedAt: createdAt,
  }, {
    uuid: "55555555-5555-4555-9555-555555555554",
    familyUuid: FAMILY_UUID,
    userUuid: members[0].userUuid,
    categoryUuid: categories[1].uuid,
    category: null,
    amount: 1400,
    description: "버스 요금",
    date: "2026-10-01T08:30:00.000Z",
    excludeFromBudget: false,
    createdAt,
    updatedAt: createdAt,
  }, {
    uuid: "55555555-5555-4555-9555-555555555555",
    familyUuid: FAMILY_UUID,
    userUuid: members[0].userUuid,
    categoryUuid: categories[2].uuid,
    category: null,
    amount: 2300,
    description: "세탁 세제",
    date: "2026-10-01T18:00:00.000Z",
    excludeFromBudget: false,
    createdAt,
    updatedAt: createdAt,
  }],
  incomes: [{
    uuid: "55555555-5555-4555-9555-555555555552",
    familyUuid: FAMILY_UUID,
    userUuid: members[0].userUuid,
    categoryUuid: salaryIncomeCategory.uuid,
    category: { ...salaryIncomeCategory, icon: "💳" },
    amount: 3000000,
    description: "10월 월급",
    date: "2026-10-01T09:00:00.000Z",
    createdAt,
    updatedAt: createdAt,
  }],
};

const EVERY_MONTH = [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12];
const initialRecurringExpenses = [
  {
    uuid: "55555555-5555-4555-9555-555555555553",
    familyUuid: FAMILY_UUID,
    categoryUuid: livingExpenseCategory.uuid,
    category: { ...livingExpenseCategory, icon: "🏠" },
    name: "월세",
    amount: 850000,
    dayOfMonth: 25,
    lastDay: false,
    payMonths: EVERY_MONTH,
    recordMode: "AUTO",
    dueDate: "2026-10-25",
    monthStatus: "RECORDED",
    status: "ACTIVE",
    createdAt,
    updatedAt: createdAt,
  },
];
let recurringExpenses = initialRecurringExpenses;
let pendingConfirmations = [];

const RECURRING_INCOME_UUID = "66666666-6666-4666-8666-666666666661";
let recurringIncomes = [];
// 수정 요청을 반영한 지출. transactions.expenses 는 초기값이다
let expenses = transactions.expenses;
// 삭제한 것도 남긴다. 지난 지출은 삭제한 결제수단의 이름을 계속 보인다
let paymentMethods = [];

/** 새 정기 지출. 백엔드처럼 말일이면 dayOfMonth 를 31 로 준다. 다음 날부터 적용되므로 이번 달은 적용 전이다 */
function toRecurringExpense(body, previous = {}) {
  const { lastDay, dayOfMonth, ...rest } = body;
  const payDay = lastDay
    ? { lastDay: true, dayOfMonth: 31 }
    : dayOfMonth && { lastDay: false, dayOfMonth };
  const category = categories.find(({ uuid }) => uuid === (body.categoryUuid ?? previous.categoryUuid));
  return {
    uuid: "55555555-5555-4555-9555-555555555558",
    familyUuid: FAMILY_UUID,
    dueDate: null,
    monthStatus: "NOT_APPLIED",
    status: "ACTIVE",
    createdAt,
    ...previous,
    ...rest,
    ...payDay,
    category: category ?? null,
    updatedAt: createdAt,
  };
}

/** 확인을 기다리는 자동차세와 그 예정 알림을 더한다. 예정일은 한국 시간으로 사흘 뒤다 */
function addPendingCarTax() {
  const due = new Date(Date.now() + (9 + 72) * 60 * 60 * 1000).toISOString().slice(0, 10);
  const carTax = {
    ...toRecurringExpense({
      name: "자동차세",
      amount: 150000,
      categoryUuid: livingExpenseCategory.uuid,
      dayOfMonth: Number(due.slice(8)),
      payMonths: [Number(due.slice(5, 7))],
      recordMode: "CONFIRM",
    }),
    uuid: "55555555-5555-4555-9555-555555555557",
    dueDate: due,
    monthStatus: "PENDING",
  };
  recurringExpenses = [...recurringExpenses, carTax];
  pendingConfirmations = [{
    recurringExpenseUuid: carTax.uuid,
    name: carTax.name,
    amount: carTax.amount,
    categoryUuid: carTax.categoryUuid,
    category: carTax.category,
    yearMonth: due.slice(0, 7),
    dueDate: due,
  }];
  return pendingConfirmations[0];
}

function toRecurringIncome(body, previous) {
  const categoryUuid = body?.categoryUuid ?? previous?.categoryUuid;
  const category = categories.find((candidate) => candidate.uuid === categoryUuid) ?? null;
  return {
    uuid: previous?.uuid ?? RECURRING_INCOME_UUID,
    name: body?.name ?? previous?.name,
    amount: body?.amount ?? previous?.amount,
    categoryUuid,
    category: category && { uuid: category.uuid, name: category.name, icon: category.icon, color: category.color, type: category.type },
    schedule: body?.schedule
      ? { kind: body.schedule.kind, dayOfMonth: body.schedule.dayOfMonth ?? null }
      : previous?.schedule,
    processedForMonth: previous?.processedForMonth ?? false,
  };
}

/** 백엔드처럼 활성 결제수단만 이름순으로 준다 */
function listPaymentMethods() {
  return paymentMethods
    .filter((method) => !method.deleted)
    .map(({ uuid, name }) => ({ uuid, name }))
    .sort((left, right) => left.name.localeCompare(right.name, "ko"));
}

/** 같은 이름이면 있는 것을 주고, 삭제한 것이면 되살린다 */
function addPaymentMethod(name) {
  const same = paymentMethods.find((method) => method.name.toLowerCase() === name.toLowerCase());
  if (same) {
    const restored = same.deleted ? { uuid: same.uuid, name } : same;
    paymentMethods = paymentMethods.map((method) => (method.uuid === same.uuid ? restored : method));
    return { uuid: restored.uuid, name: restored.name, created: false };
  }
  const uuid = `99999999-9999-4999-8999-${String(paymentMethods.length + 1).padStart(12, "0")}`;
  paymentMethods = [...paymentMethods, { uuid, name }];
  return { uuid, name, created: true };
}

/** 지출에는 UUID 만 저장하고 이름은 읽을 때 채운다. 이름을 바꾸면 지난 지출에도 새 이름이 보인다 */
function withPaymentMethodName(expense) {
  const method = paymentMethods.find(({ uuid }) => uuid === expense.paymentMethodUuid);
  return { ...expense, paymentMethodUuid: method?.uuid ?? null, paymentMethodName: method?.name ?? null };
}

const recurringExpenseDueNotification = {
  notificationUuid: "44444444-4444-4444-8444-444444444444",
  familyUuid: FAMILY_UUID,
  userUuid: null,
  type: "RECURRING_EXPENSE_DUE",
  typeDisplayName: "고정비 납부 예정",
  title: "고정비 납부 예정",
  message: "7일 안에 낼 고정비가 있어요: 자동차세",
  referenceUuid: null,
  referenceType: null,
  yearMonth: "2026-10",
  isRead: true,
  createdAt,
};

const recurringIncomeNotification = {
  notificationUuid: "44444444-4444-4444-8444-444444444443",
  familyUuid: FAMILY_UUID,
  userUuid: null,
  type: "RECURRING_INCOME_CREATED",
  typeDisplayName: "반복 수입 자동 기록",
  title: "반복 수입 자동 기록",
  message: "오늘 반복 수입 2건이 자동으로 기록되었습니다.",
  referenceUuid: null,
  referenceType: null,
  yearMonth: "2026-01",
  isRead: false,
  createdAt,
};

const installments = [
  {
    uuid: "77777777-7777-4777-8777-777777777771",
    userUuid: USER_UUID,
    name: "노트북",
    totalAmount: 1200000,
    installmentMonths: 12,
    startMonth: "2026-08",
    endMonth: "2027-07",
    memo: null,
    monthlyAmount: 100000,
    firstMonthAmount: 100000,
    currentRound: 3,
    thisMonthAmount: 100000,
    remainingAmount: 900000,
    progress: "IN_PROGRESS",
    createdAt,
    updatedAt: createdAt,
  },
  {
    uuid: "77777777-7777-4777-8777-777777777772",
    userUuid: USER_UUID,
    name: "청소기",
    totalAmount: 600000,
    installmentMonths: 6,
    startMonth: "2026-03",
    endMonth: "2026-08",
    memo: null,
    monthlyAmount: 100000,
    firstMonthAmount: 100000,
    currentRound: 6,
    thisMonthAmount: 0,
    remainingAmount: 0,
    progress: "COMPLETED",
    createdAt,
    updatedAt: createdAt,
  },
];

// 백엔드 InvitationService 가 만드는 토큰과 같은 형식(영문 대소문자와 숫자 32자)
const invitationToken = "BrowserInviteToken0123456789abcd";

const invitation = {
  uuid: "66666666-6666-4666-8666-666666666666",
  familyUuid: FAMILY_UUID,
  familyName: family.name,
  token: invitationToken,
  status: "PENDING",
  expiresAt: "2099-01-02T00:00:00.000Z",
  createdAt,
  // 백엔드 InvitationResponse 의 원시형 boolean isExpired, isUsed 는 Jackson 이 expired, used 로 직렬화한다.
  expired: false,
  used: false,
  inviter: {
    name: "초대자",
    avatarUrl: null,
  },
  memberCount: family.memberCount,
};

function sendJson(response, status, body) {
  response.writeHead(status, { "Content-Type": "application/json; charset=utf-8" });
  response.end(JSON.stringify(body));
}

const server = createServer(async (request, response) => {
  const method = request.method ?? "GET";
  const requestUrl = new URL(request.url ?? "/", `http://${request.headers.host}`);
  // 두 번째 가족의 자료는 첫 가족과 같다
  const pathname = requestUrl.pathname.replace(SECOND_FAMILY_UUID, FAMILY_UUID);

  if (method === "POST" && pathname === "/__test/reset") {
    unhandledRequests.length = 0;
    createdTransactions.length = 0;
    transactionRequestSizes.length = 0;
    categoriesAreEmpty = false;
    nextExpenseUpdateIsRejected = false;
    transactionsAreEmpty = false;
    transactionTotalElements = null;
    categorySummaryIsEmpty = false;
    budgetIsConfigured = true;
    recurringExpenses = initialRecurringExpenses;
    pendingConfirmations = [];
    recurringIncomes = [];
    expenses = transactions.expenses;
    paymentMethods = [];
    recurringIncomeNotificationIsShown = false;
    authRefreshStatus = null;
    authRefreshRequests = 0;
    families = [family];
    defaultFamilyUuid = FAMILY_UUID;
    responseDelays.clear();
    extraNotificationCount = 0;
    setNotificationsHeld(false);
    sendJson(response, 200, { success: true });
    return;
  }
  if (pathname === "/__test/auth-refresh") {
    if (method === "POST") {
      const { status } = await readJson(request);
      authRefreshStatus = status;
    }
    sendJson(response, 200, { requests: authRefreshRequests });
    return;
  }
  if (authRefreshStatus !== null && pathname.startsWith("/api/v1/")) {
    if (method === "POST" && pathname === "/api/v1/auth/refresh") {
      authRefreshRequests += 1;
      if (authRefreshStatus === 200) {
        sendJson(response, 200, {
          success: true,
          data: {
            accessToken: refreshedAccessToken,
            refreshToken: "browser-test-refreshed-refresh-token",
            issuedAt: new Date().toISOString(),
            expiredAt: new Date(Date.now() + 15 * 60 * 1000).toISOString(),
          },
        });
      } else {
        sendJson(response, authRefreshStatus, {
          success: false,
          code: authRefreshStatus === 401 ? "A002" : "C003",
          message: "토큰을 갱신하지 못했습니다",
        });
      }
      return;
    }
    if (request.headers.authorization !== `Bearer ${refreshedAccessToken}`) {
      sendJson(response, 401, {
        success: false,
        code: "A002",
        message: "세션이 만료되었습니다",
      });
      return;
    }
  }
  if (method === "GET" && pathname === "/__test/created-transactions") {
    sendJson(response, 200, createdTransactions);
    return;
  }
  if (method === "GET" && pathname === "/__test/transaction-request-sizes") {
    sendJson(response, 200, transactionRequestSizes);
    return;
  }
  if (method === "POST" && pathname === "/__test/pending-recurring-expense") {
    sendJson(response, 200, { success: true, data: addPendingCarTax() });
    return;
  }
  if (method === "POST" && pathname === "/__test/recurring-income-notification") {
    recurringIncomeNotificationIsShown = true;
    sendJson(response, 200, { success: true });
    return;
  }
  if (method === "POST" && pathname === "/__test/reject-expense-update") {
    nextExpenseUpdateIsRejected = true;
    sendJson(response, 200, { success: true });
    return;
  }
  if (method === "POST" && pathname === "/__test/second-family") {
    families = [family, secondFamily];
    sendJson(response, 200, { success: true });
    return;
  }
  if (method === "POST" && pathname === "/__test/no-family") {
    families = [];
    defaultFamilyUuid = null;
    sendJson(response, 200, { success: true });
    return;
  }
  if (method === "POST" && pathname === "/__test/categories") {
    const body = await readJson(request);
    if (typeof body?.empty !== "boolean") {
      sendJson(response, 400, { success: false, message: "Expected an empty boolean" });
      return;
    }
    categoriesAreEmpty = body.empty;
    sendJson(response, 200, { success: true });
    return;
  }
  if (method === "POST" && pathname === "/__test/transactions") {
    const body = await readJson(request);
    if (typeof body?.empty !== "boolean") {
      sendJson(response, 400, { success: false, message: "Expected an empty boolean" });
      return;
    }
    transactionsAreEmpty = body.empty;
    sendJson(response, 200, { success: true });
    return;
  }
  if (method === "POST" && pathname === "/__test/transactions-total") {
    const body = await readJson(request);
    if (!Number.isInteger(body?.totalElements) || body.totalElements < 0) {
      sendJson(response, 400, { success: false, message: "Expected a non-negative integer totalElements" });
      return;
    }
    transactionTotalElements = body.totalElements;
    sendJson(response, 200, { success: true });
    return;
  }
  if (method === "POST" && pathname === "/__test/category-summary") {
    const body = await readJson(request);
    if (typeof body?.empty !== "boolean") {
      sendJson(response, 400, { success: false, message: "Expected an empty boolean" });
      return;
    }
    categorySummaryIsEmpty = body.empty;
    sendJson(response, 200, { success: true });
    return;
  }
  if (method === "POST" && pathname === "/__test/budget") {
    const body = await readJson(request);
    if (typeof body?.configured !== "boolean") {
      sendJson(response, 400, { success: false, message: "Expected a configured boolean" });
      return;
    }
    budgetIsConfigured = body.configured;
    sendJson(response, 200, { success: true });
    return;
  }
  if (method === "POST" && pathname === "/__test/notifications-count") {
    const body = await readJson(request);
    if (!Number.isInteger(body?.extra) || body.extra < 0) {
      sendJson(response, 400, { success: false, message: "Expected a non-negative integer extra" });
      return;
    }
    extraNotificationCount = body.extra;
    sendJson(response, 200, { success: true });
    return;
  }
  if (method === "POST" && pathname === "/__test/notifications-delay") {
    const body = await readJson(request);
    if (typeof body?.hold !== "boolean") {
      sendJson(response, 400, { success: false, message: "Expected a hold boolean" });
      return;
    }
    setNotificationsHeld(body.hold);
    sendJson(response, 200, { success: true });
    return;
  }
  if (method === "POST" && pathname === "/__test/delay") {
    const body = await readJson(request);
    const isApiPath = typeof body?.pathPrefix === "string"
      && body.pathPrefix.startsWith("/api/v1/");
    const isValidDelay = typeof body?.ms === "number"
      && Number.isFinite(body.ms)
      && body.ms >= 0;
    if (!isApiPath || !isValidDelay) {
      sendJson(response, 400, { success: false, message: "Expected an API pathPrefix and a non-negative ms" });
      return;
    }
    setResponseDelay(body.pathPrefix, body.ms);
    sendJson(response, 200, { success: true });
    return;
  }
  if (method === "GET" && pathname === "/__test/unhandled") {
    sendJson(response, 200, unhandledRequests);
    return;
  }
  await waitForResponseDelay(pathname);
  if (method === "POST" && pathname === `/api/v1/families/${FAMILY_UUID}/expenses`) {
    const body = await readJson(request);
    createdTransactions.push({ path: pathname, body });
    sendJson(response, 200, {
      success: true,
      data: {
        uuid: "55555555-5555-4555-9555-555555555556",
        familyUuid: FAMILY_UUID,
        userUuid: members[0].userUuid,
        categoryUuid: body?.categoryUuid,
        category: null,
        amount: body?.amount,
        description: body?.description ?? null,
        date: body?.date,
        excludeFromBudget: body?.excludeFromBudget ?? false,
        createdAt,
        updatedAt: createdAt,
      },
    });
    return;
  }
  const updatedExpense = method === "PUT"
    ? expenses.find((expense) => pathname === `/api/v1/families/${FAMILY_UUID}/expenses/${expense.uuid}`)
    : undefined;
  if (updatedExpense) {
    const body = await readJson(request);
    createdTransactions.push({ path: pathname, method, body });
    // 백엔드처럼 보내지 않은 값은 남기고, 환급액이 0 이면 날짜를 지우고, 실부담액을 계산해 준다
    const { clearPaymentMethod, ...changes } = body;
    // 백엔드처럼 환급액보다 작은 결제 금액은 거절한다
    const exceedsAmount = (body.amount ?? updatedExpense.amount) < (body.refundAmount ?? updatedExpense.refundAmount ?? 0);
    if (nextExpenseUpdateIsRejected || exceedsAmount) {
      nextExpenseUpdateIsRejected = false;
      sendJson(response, 400, { success: false, code: "E002", message: "환급액은 결제 금액보다 클 수 없습니다" });
      return;
    }
    const chosen = paymentMethods.find(({ uuid }) => uuid === body.paymentMethodUuid);
    if (body.paymentMethodUuid && body.paymentMethodUuid !== updatedExpense.paymentMethodUuid && (!chosen || chosen.deleted)) {
      sendJson(response, 404, { success: false, code: "PM001", message: "결제수단을 찾을 수 없습니다" });
      return;
    }
    const merged = { refundAmount: 0, refundedOn: null, ...updatedExpense, ...changes };
    const saved = {
      ...merged,
      paymentMethodUuid: clearPaymentMethod ? null : merged.paymentMethodUuid ?? null,
      refundedOn: merged.refundAmount > 0 ? merged.refundedOn : null,
      netAmount: merged.amount - merged.refundAmount,
    };
    expenses = expenses.map((expense) => (expense.uuid === saved.uuid ? saved : expense));
    sendJson(response, 200, { success: true, data: withPaymentMethodName(saved) });
    return;
  }
  if (method === "GET" && pathname === "/api/v1/families") {
    sendJson(response, 200, { success: true, data: families });
    return;
  }
  if (method === "POST" && pathname === "/api/v1/families") {
    // 백엔드처럼 첫 가족은 기본 가족으로 정한다
    families = [...families, family];
    defaultFamilyUuid ??= FAMILY_UUID;
    sendJson(response, 200, { success: true, data: family });
    return;
  }
  if (method === "POST" && pathname === "/api/v1/invitations/accept") {
    // 백엔드처럼 구성원으로만 넣고 기본 가족은 바꾸지 않는다
    families = [...families, family];
    sendJson(response, 200, { success: true, data: null });
    return;
  }
  if (method === "PUT" && pathname === "/api/v1/users/me/profile") {
    const body = await readJson(request);
    defaultFamilyUuid = body?.defaultFamilyUuid ?? defaultFamilyUuid;
    sendJson(response, 200, { success: true, data: null });
    return;
  }
  if (method === "GET" && pathname === "/api/v1/users/me/profile") {
    sendJson(response, 200, {
      success: true,
      data: {
        userUuid: members[0].userUuid,
        timezone: "Asia/Seoul",
        language: "ko",
        currency: "KRW",
        defaultFamilyUuid,
        createdAt,
        updatedAt: createdAt,
      },
    });
    return;
  }
  if (method === "GET" && pathname === "/api/v1/users/me/api-tokens") {
    sendJson(response, 200, { success: true, data: [] });
    return;
  }
  if (method === "GET" && pathname === `/api/v1/families/${FAMILY_UUID}/categories`) {
    sendJson(response, 200, { success: true, data: categoriesAreEmpty ? [] : categories });
    return;
  }
  if (method === "GET" && pathname === `/api/v1/families/${FAMILY_UUID}/members`) {
    sendJson(response, 200, { success: true, data: members });
    return;
  }
  if (method === "GET" && pathname === `/api/v1/families/${FAMILY_UUID}/dashboard/daily-stats`) {
    sendJson(response, 200, {
      success: true,
      data: {
        year: 2026,
        month: 10,
        dailyStats: [{
          date: "2026-10-01",
          income: 3000000,
          expense: 16200,
          memberExpenses: [{ userUuid: members[0].userUuid, amount: 16200 }],
        }],
        totalIncome: 3000000,
        totalExpense: 16200,
      },
    });
    return;
  }
  if (method === "GET" && pathname === `/api/v1/families/${FAMILY_UUID}/budget-items`) {
    sendJson(response, 200, { success: true, data: [] });
    return;
  }
  if (method === "GET" && pathname === `/api/v1/families/${FAMILY_UUID}/dashboard/budget-summary`) {
    sendJson(response, 200, {
      success: true,
      data: {
        year: 2026,
        month: 10,
        total: { spent: 166200, limit: family.monthlyBudget },
        living: { spent: 16200, limit: Math.max(family.monthlyBudget - 400000, 0) },
        allocationExceeded: family.monthlyBudget > 0 && 400000 > family.monthlyBudget,
        items: [{
          budgetItemUuid: "00000000-0000-4000-8000-0000000000b1",
          name: "용돈",
          limit: 400000,
          spent: 150000,
        }],
      },
    });
    return;
  }
  if (method === "GET" && pathname === `/api/v1/families/${FAMILY_UUID}/dashboard/stats/monthly`) {
    const budget = budgetIsConfigured ? family.monthlyBudget : 0;
    const monthlyExpense = budgetIsConfigured ? 16200 : 0;
    sendJson(response, 200, {
      success: true,
      data: {
        monthlyExpense,
        monthlyIncome: 3000000,
        remainingBudget: budget - monthlyExpense,
        familyMembers: family.memberCount,
        budget,
        year: 2026,
        month: 10,
      },
    });
    return;
  }
  if (method === "GET" && pathname === `/api/v1/families/${FAMILY_UUID}/dashboard/stats/monthly-trend`) {
    const [fromYear, fromMonth] = (requestUrl.searchParams.get("from") ?? "2026-10").split("-").map(Number);
    const [toYear, toMonth] = (requestUrl.searchParams.get("to") ?? "2026-10").split("-").map(Number);
    const monthCount = (toYear - fromYear) * 12 + (toMonth - fromMonth) + 1;
    const points = Array.from({ length: Math.max(monthCount, 0) }, (_, index) => {
      const monthIndex = fromYear * 12 + (fromMonth - 1) + index;
      return {
        year: Math.floor(monthIndex / 12),
        month: (monthIndex % 12) + 1,
        totalExpense: 100000 * (index + 1),
      };
    });
    const total = points.reduce((sum, point) => sum + point.totalExpense, 0);
    sendJson(response, 200, {
      success: true,
      data: { points, average: points.length > 0 ? Math.round(total / points.length) : 0 },
    });
    return;
  }
  if (method === "GET" && pathname === `/api/v1/families/${FAMILY_UUID}/dashboard/stats/category-breakdown`) {
    sendJson(response, 200, {
      success: true,
      data: {
        year: 2026,
        month: 10,
        totalExpense: 16200,
        items: [
          { category: categories[0], icon: "🍚", color: categories[0].color, totalAmount: 10000, percentage: 61.73 },
          { category: categories[1], icon: "🚌", color: categories[1].color, totalAmount: 4000, percentage: 24.69 },
          { category: { uuid: "33333333-3333-4333-8333-333333333399", name: "생활" }, icon: "🏠", color: categories[0].color, totalAmount: 2200, percentage: 13.58 },
        ].map(({ category, ...item }) => ({
          categoryUuid: category.uuid,
          name: category.name,
          ...item,
          deltaPercent: null,
          previousAmount: null,
        })),
      },
    });
    return;
  }
  if (method === "GET" && pathname === `/api/v1/families/${FAMILY_UUID}/expenses`) {
    const paymentMethodId = requestUrl.searchParams.get("paymentMethodId");
    const items = expenses
      .filter((expense) => !paymentMethodId || expense.paymentMethodUuid === paymentMethodId)
      .map(withPaymentMethodName);
    transactionRequestSizes.push(requestUrl.searchParams.get("size"));
    sendJson(response, 200, {
      success: true,
      data: {
        items: transactionsAreEmpty ? [] : items,
        totalElements: transactionsAreEmpty ? 0 : transactionTotalElements ?? items.length,
        totalPages: 1,
        currentPage: 0,
      },
    });
    return;
  }
  if (method === "GET" && pathname === `/api/v1/families/${FAMILY_UUID}/incomes`) {
    transactionRequestSizes.push(requestUrl.searchParams.get("size"));
    sendJson(response, 200, {
      success: true,
      data: {
        items: transactionsAreEmpty ? [] : transactions.incomes,
        totalElements: transactionsAreEmpty ? 0 : transactionTotalElements ?? transactions.incomes.length,
        totalPages: 1,
        currentPage: 0,
      },
    });
    return;
  }
  if (method === "GET" && pathname === `/api/v1/families/${FAMILY_UUID}/recurring-expenses/monthly-total`) {
    sendJson(response, 200, { success: true, data: 850000 });
    return;
  }
  const recurringExpensesPath = `/api/v1/families/${FAMILY_UUID}/recurring-expenses`;
  if (method === "GET" && pathname === recurringExpensesPath) {
    sendJson(response, 200, {
      success: true,
      data: { items: recurringExpenses, totalMonthlyAmount: 850000, pendingConfirmations },
    });
    return;
  }
  if (method === "POST" && pathname === recurringExpensesPath) {
    const body = await readJson(request);
    // 백엔드처럼 없는 카테고리로는 등록하지 않는다
    if (categoriesAreEmpty) {
      sendJson(response, 404, { success: false, code: "CT001", message: "카테고리를 찾을 수 없습니다" });
      return;
    }
    createdTransactions.push({ path: pathname, method, body });
    const created = toRecurringExpense(body);
    recurringExpenses = [...recurringExpenses, created];
    sendJson(response, 201, { success: true, data: created });
    return;
  }
  const savedRecurringExpense = recurringExpenses.find(({ uuid }) =>
    pathname.startsWith(`${recurringExpensesPath}/${uuid}`));
  if (method === "PUT" && savedRecurringExpense) {
    const body = await readJson(request);
    createdTransactions.push({ path: pathname, method, body });
    const updated = toRecurringExpense(body, savedRecurringExpense);
    recurringExpenses = recurringExpenses.map((item) => (item.uuid === updated.uuid ? updated : item));
    sendJson(response, 200, { success: true, data: updated });
    return;
  }
  if (method === "POST" && savedRecurringExpense && pathname.endsWith("/confirm")) {
    const body = await readJson(request);
    const isPending = pendingConfirmations.some(({ recurringExpenseUuid, yearMonth }) =>
      recurringExpenseUuid === savedRecurringExpense.uuid && yearMonth === body.yearMonth);
    if (!isPending) {
      sendJson(response, 409, { success: false, code: "RE003", message: "이미 기록한 달의 반복 지출입니다" });
      return;
    }
    createdTransactions.push({ path: pathname, method, body });
    pendingConfirmations = [];
    recurringExpenses = recurringExpenses.map((item) =>
      item.uuid === savedRecurringExpense.uuid ? { ...item, monthStatus: "RECORDED" } : item);
    sendJson(response, 201, { success: true, data: null });
    return;
  }
  const paymentMethodsPath = `/api/v1/families/${FAMILY_UUID}/payment-methods`;
  if (method === "GET" && pathname === paymentMethodsPath) {
    sendJson(response, 200, { success: true, data: listPaymentMethods() });
    return;
  }
  if (method === "POST" && pathname === paymentMethodsPath) {
    const { name } = await readJson(request);
    const added = addPaymentMethod(name);
    sendJson(response, added.created ? 201 : 200, { success: true, data: added });
    return;
  }
  if (pathname.startsWith(`${paymentMethodsPath}/`) && (method === "PUT" || method === "DELETE")) {
    const uuid = pathname.slice(paymentMethodsPath.length + 1);
    const active = listPaymentMethods();
    if (!active.some((item) => item.uuid === uuid)) {
      sendJson(response, 404, { success: false, code: "PM001", message: "결제수단을 찾을 수 없습니다" });
      return;
    }
    const { name } = method === "PUT" ? await readJson(request) : {};
    if (name && active.some((item) => item.uuid !== uuid && item.name.toLowerCase() === name.toLowerCase())) {
      sendJson(response, 409, { success: false, code: "PM002", message: "같은 이름의 결제수단이 있습니다" });
      return;
    }
    paymentMethods = paymentMethods.map((item) => {
      if (item.uuid !== uuid) return item;
      return name ? { ...item, name } : { ...item, deleted: true };
    });
    sendJson(response, 200, { success: true, data: name ? { uuid, name } : null });
    return;
  }
  const recurringIncomesPath = `/api/v1/families/${FAMILY_UUID}/recurring-incomes`;
  if (method === "GET" && pathname === recurringIncomesPath) {
    sendJson(response, 200, { success: true, data: { items: recurringIncomes } });
    return;
  }
  if (method === "POST" && pathname === recurringIncomesPath) {
    const body = await readJson(request);
    createdTransactions.push({ path: pathname, method, body });
    const created = toRecurringIncome(body);
    recurringIncomes = [created];
    sendJson(response, 201, { success: true, data: created });
    return;
  }
  if (pathname === `${recurringIncomesPath}/${RECURRING_INCOME_UUID}` && (method === "PUT" || method === "DELETE")) {
    const body = method === "PUT" ? await readJson(request) : null;
    createdTransactions.push({ path: pathname, method, body });
    const current = recurringIncomes.find((item) => item.uuid === RECURRING_INCOME_UUID);
    if (!current) {
      sendJson(response, 404, { success: false, code: "RI001", message: "반복 수입을 찾을 수 없습니다" });
      return;
    }
    if (method === "PUT") {
      const updated = toRecurringIncome(body, current);
      recurringIncomes = [updated];
      sendJson(response, 200, { success: true, data: updated });
    } else {
      recurringIncomes = [];
      sendJson(response, 200, { success: true, data: null });
    }
    return;
  }
  if (method === "GET" && pathname === `/api/v1/families/${FAMILY_UUID}/installments`) {
    sendJson(response, 200, { success: true, data: installments });
    return;
  }
  if (method === "GET" && pathname === `/api/v1/families/${FAMILY_UUID}/dashboard/expenses/by-category`) {
    sendJson(response, 200, {
      success: true,
      data: categorySummaryIsEmpty ? {
        totalExpense: 0,
        categoryStats: [],
      } : {
        totalExpense: 50100,
        categoryStats: [
          { categoryUuid: categories[0].uuid, categoryName: "식비", categoryIcon: "🍚", categoryColor: categories[0].color, totalAmount: 15000, count: 5, percentage: 30 },
          { categoryUuid: categories[1].uuid, categoryName: "교통", categoryIcon: "🚌", categoryColor: categories[1].color, totalAmount: 12500, count: 4, percentage: 25 },
          { categoryUuid: categories[2].uuid, categoryName: "생활", categoryIcon: "🏠", categoryColor: categories[2].color, totalAmount: 10000, count: 3, percentage: 20 },
          { categoryUuid: "33333333-3333-4333-8333-333333333337", categoryName: "카페", categoryIcon: "☕", categoryColor: "oklch(0.520 0.110 60)", totalAmount: 6000, count: 2, percentage: 12 },
          { categoryUuid: "33333333-3333-4333-8333-333333333335", categoryName: "쇼핑", categoryIcon: "🛍️", categoryColor: "oklch(0.560 0.140 330)", totalAmount: 4100, count: 2, percentage: 8 },
          { categoryUuid: "33333333-3333-4333-8333-333333333336", categoryName: "기타", categoryIcon: "📦", categoryColor: "oklch(0.510 0.015 230)", totalAmount: 2500, count: 1, percentage: 5 },
        ],
      },
    });
    return;
  }
  if (method === "GET" && pathname === `/api/v1/families/${FAMILY_UUID}/notifications/unread-count`) {
    sendJson(response, 200, { success: true, data: { unreadCount: 1 } });
    return;
  }
  if (method === "GET" && pathname === `/api/v1/families/${FAMILY_UUID}/notifications`) {
    await waitForNotifications();
    const items = [
      ...(recurringIncomeNotificationIsShown ? [recurringIncomeNotification] : []),
      ...(pendingConfirmations.length > 0 ? [recurringExpenseDueNotification] : []),
      ...notifications,
      ...Array.from({ length: extraNotificationCount }, (_, index) => ({
        ...notifications[1],
        notificationUuid: `44444444-4444-4444-9444-${String(index).padStart(12, "0")}`,
        title: `추가 알림 ${index + 1}`,
      })),
    ];
    sendJson(response, 200, { success: true, data: { notifications: items, unreadCount: 1, totalCount: items.length } });
    return;
  }
  if (method === "GET" && pathname === `/api/v1/invitations/token/${invitationToken}`) {
    sendJson(response, 200, { success: true, data: invitation });
    return;
  }

  const requestName = `${method} ${pathname}`;
  unhandledRequests.push(requestName);
  sendJson(response, 404, { success: false, message: `Unsupported test backend path: ${requestName}` });
});

function setNotificationsHeld(hold) {
  notificationsAreHeld = hold;
  if (hold && !notificationHold) {
    let release;
    const promise = new Promise((resolve) => {
      release = resolve;
    });
    notificationHold = { promise, release };
  }
  if (!hold && notificationHold) {
    notificationHold.release();
    notificationHold = undefined;
  }
}

async function waitForNotifications() {
  if (!notificationsAreHeld) return;
  await notificationHold.promise;
}

function setResponseDelay(pathPrefix, ms) {
  if (ms === 0) {
    responseDelays.delete(pathPrefix);
    return;
  }
  responseDelays.set(pathPrefix, ms);
}

async function waitForResponseDelay(pathname) {
  const matchingDelays = [...responseDelays]
    .filter(([pathPrefix]) => pathname.startsWith(pathPrefix))
    .map(([, ms]) => ms);
  const delayMs = Math.max(0, ...matchingDelays);
  if (delayMs > 0) {
    await new Promise((resolve) => setTimeout(resolve, delayMs));
  }
}

async function readJson(request) {
  let body = "";
  for await (const chunk of request) {
    body += chunk;
  }
  try {
    return JSON.parse(body);
  } catch {
    return null;
  }
}

server.listen(BACKEND_PORT, "127.0.0.1", () => {
  console.log(`Fake backend listening on ${BACKEND_PORT}`);
});
