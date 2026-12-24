/**
 * 가족마다 자료가 다른 가짜 백엔드.
 *
 * browser/fake-backend.mjs 는 두 번째 가족에 첫 가족과 같은 자료를 주고 어느 가족에 썼는지 남기지 않는다.
 * 여기서 두 번째 가족의 자료를 구분되게 바꾸고, 거래, 정기 등록, 카테고리, 예산 항목, 할부, 결제수단, 초대 링크 쓰기를 가족과 함께 기록한다.
 * 백엔드처럼 다른 가족의 카테고리로 쓰는 요청은 거절한다. 나머지는 그대로 넘긴다.
 * 예산 항목과 고정 수입은 browser/fake-backend.mjs 가 빈 목록을 주므로 고칠 항목을 여기서 하나씩 준다.
 * 초대 링크는 browser/fake-backend.mjs 에 목록과 생성이 없어 여기서 준다. 토큰으로 어느 가족의 링크인지 구분한다.
 */
import { createServer } from "node:http";
import { BACKEND_BASE_URL, FAMILY_UUID, SECOND_FAMILY_UUID } from "../browser/settings.ts";
import { FAMILY_BACKEND_PORT, FAMILY_INVITATION_TOKEN, SECOND_FAMILY_INVITATION_TOKEN } from "./settings.ts";

const CATEGORY_PREFIX = "33333333-3333-4333-8333-";
const SECOND_CATEGORY_PREFIX = "33333333-3333-4333-9333-";
const createdAt = "2026-01-01T00:00:00.000Z";
const WRITE_PATH = /^\/api\/v1\/families\/([^/]+)\/(expenses|incomes|categories|recurring-expenses|recurring-incomes|budget-items|installments|payment-methods)(?:\/[^/]+)?$/;

const LIST_PATH = /^\/api\/v1\/families\/[^/]+\/(budget-items|recurring-incomes)$/;
const INVITATION_PATH = /^\/api\/v1\/invitations\/families\/([^/]+)$/;

const lists = {
  "budget-items": [{
    uuid: "88888888-8888-4888-8888-888888888881",
    name: "용돈",
    monthlyLimit: 400000,
    categoryUuids: [`${CATEGORY_PREFIX}333333333331`],
    createdAt,
    updatedAt: createdAt,
  }],
  "recurring-incomes": {
    items: [{
      uuid: "66666666-6666-4666-8666-666666666661",
      name: "정기 급여",
      amount: 3200000,
      categoryUuid: `${CATEGORY_PREFIX}333333333334`,
      category: { uuid: `${CATEGORY_PREFIX}333333333334`, name: "급여", icon: "💰", color: "oklch(0.650 0.140 145)", type: "INCOME" },
      schedule: { kind: "LAST_DAY", dayOfMonth: null },
      processedForMonth: false,
    }],
  },
};

let writes = [];

const toInvitation = (familyUuid) => ({
  uuid: familyUuid === SECOND_FAMILY_UUID
    ? "77777777-7777-4777-8777-777777777772"
    : "77777777-7777-4777-8777-777777777771",
  familyUuid,
  familyName: null,
  token: familyUuid === SECOND_FAMILY_UUID ? SECOND_FAMILY_INVITATION_TOKEN : FAMILY_INVITATION_TOKEN,
  status: "PENDING",
  expiresAt: "2099-01-02T00:00:00.000Z",
  createdAt,
  inviter: null,
  memberCount: null,
});

const toSecondFamily = (text) => text
  .replaceAll(FAMILY_UUID, SECOND_FAMILY_UUID)
  .replaceAll(CATEGORY_PREFIX, SECOND_CATEGORY_PREFIX)
  .replaceAll("점심 식사", "두 번째 가족 점심")
  .replaceAll("10월 월급", "두 번째 가족 월급")
  .replaceAll("월세", "두 번째 가족 월세")
  .replaceAll("용돈", "두 번째 가족 용돈")
  .replaceAll("정기 급여", "두 번째 가족 급여")
  .replaceAll("노트북", "두 번째 가족 노트북");

function sendJson(response, status, body) {
  response.writeHead(status, { "Content-Type": "application/json; charset=utf-8" });
  response.end(typeof body === "string" ? body : JSON.stringify(body));
}

function handleWrite(method, [, familyUuid, resource], text, response) {
  const body = JSON.parse(text);
  const prefix = familyUuid === SECOND_FAMILY_UUID ? SECOND_CATEGORY_PREFIX : CATEGORY_PREFIX;
  const categoryUuids = body.categoryUuids ?? (body.categoryUuid ? [body.categoryUuid] : []);
  if (categoryUuids.some((uuid) => !uuid.startsWith(prefix))) {
    sendJson(response, 404, { success: false, code: "CT001", message: "카테고리를 찾을 수 없습니다" });
    return;
  }
  writes.push({ method, familyUuid, resource });
  sendJson(response, 200, {
    success: true,
    data: { uuid: `${prefix}333333333399`, familyUuid, createdAt, updatedAt: createdAt, ...body },
  });
}

const server = createServer(async (request, response) => {
  const method = request.method ?? "GET";
  const url = new URL(request.url ?? "/", BACKEND_BASE_URL);
  let text = "";
  for await (const chunk of request) text += chunk;

  if (url.pathname === "/__test/writes") {
    if (method === "DELETE") writes = [];
    sendJson(response, 200, writes);
    return;
  }
  const writePath = WRITE_PATH.exec(url.pathname);
  if (writePath && (method === "POST" || method === "PUT")) {
    handleWrite(method, writePath, text, response);
    return;
  }

  const invitationPath = INVITATION_PATH.exec(url.pathname);
  if (invitationPath) {
    const invitation = toInvitation(invitationPath[1]);
    if (method === "POST") writes.push({ method, familyUuid: invitation.familyUuid, resource: "invitations" });
    sendJson(response, 200, { success: true, data: method === "POST" ? invitation : [invitation] });
    return;
  }

  const isSecondFamily = url.pathname.includes(`/families/${SECOND_FAMILY_UUID}`);
  const listPath = LIST_PATH.exec(url.pathname);
  if (listPath && method === "GET") {
    const list = JSON.stringify({ success: true, data: lists[listPath[1]] });
    sendJson(response, 200, isSecondFamily ? toSecondFamily(list) : list);
    return;
  }

  const upstream = await fetch(url, {
    method,
    headers: { "Content-Type": "application/json" },
    body: text || undefined,
  });
  const upstreamText = await upstream.text();
  sendJson(response, upstream.status, isSecondFamily ? toSecondFamily(upstreamText) : upstreamText);
});

server.listen(FAMILY_BACKEND_PORT, "127.0.0.1", () => {
  console.log(`Family backend listening on ${FAMILY_BACKEND_PORT}`);
});
