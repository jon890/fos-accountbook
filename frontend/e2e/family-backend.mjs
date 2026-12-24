/**
 * 가족마다 자료가 다른 가짜 백엔드.
 *
 * browser/fake-backend.mjs 는 두 번째 가족에 첫 가족과 같은 자료를 주고 어느 가족에 썼는지 남기지 않는다.
 * 여기서 두 번째 가족의 자료를 구분되게 바꾸고, 거래, 정기 등록, 카테고리 쓰기를 가족과 함께 기록한다.
 * 백엔드처럼 다른 가족의 카테고리로 쓰는 요청은 거절한다. 나머지는 그대로 넘긴다.
 */
import { createServer } from "node:http";
import { BACKEND_BASE_URL, FAMILY_UUID, SECOND_FAMILY_UUID } from "../browser/settings.ts";
import { FAMILY_BACKEND_PORT } from "./settings.ts";

const CATEGORY_PREFIX = "33333333-3333-4333-8333-";
const SECOND_CATEGORY_PREFIX = "33333333-3333-4333-9333-";
const createdAt = "2026-01-01T00:00:00.000Z";
const WRITE_PATH = /^\/api\/v1\/families\/([^/]+)\/(expenses|incomes|categories|recurring-expenses|recurring-incomes)(?:\/[^/]+)?$/;

let writes = [];

const toSecondFamily = (text) => text
  .replaceAll(FAMILY_UUID, SECOND_FAMILY_UUID)
  .replaceAll(CATEGORY_PREFIX, SECOND_CATEGORY_PREFIX)
  .replaceAll("점심 식사", "두 번째 가족 점심")
  .replaceAll("10월 월급", "두 번째 가족 월급")
  .replaceAll("월세", "두 번째 가족 월세");

function sendJson(response, status, body) {
  response.writeHead(status, { "Content-Type": "application/json; charset=utf-8" });
  response.end(typeof body === "string" ? body : JSON.stringify(body));
}

function handleWrite(method, [, familyUuid, resource], text, response) {
  const body = JSON.parse(text);
  const prefix = familyUuid === SECOND_FAMILY_UUID ? SECOND_CATEGORY_PREFIX : CATEGORY_PREFIX;
  if (body.categoryUuid && !body.categoryUuid.startsWith(prefix)) {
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

  const upstream = await fetch(url, {
    method,
    headers: { "Content-Type": "application/json" },
    body: text || undefined,
  });
  const upstreamText = await upstream.text();
  const isSecondFamily = url.pathname.includes(`/families/${SECOND_FAMILY_UUID}`);
  sendJson(response, upstream.status, isSecondFamily ? toSecondFamily(upstreamText) : upstreamText);
});

server.listen(FAMILY_BACKEND_PORT, "127.0.0.1", () => {
  console.log(`Family backend listening on ${FAMILY_BACKEND_PORT}`);
});
