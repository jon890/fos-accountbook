import { expect, signIn, test } from "./fixtures";
import { BACKEND_BASE_URL, FAMILY_UUID } from "./settings";

const refreshFixture = `${BACKEND_BASE_URL}/__test/auth-refresh`;
const calendar = "/calendar?month=2026-10&date=2026-10-01";
const expiredAt = "2020-01-01T00:00:00.000Z";

async function setRefreshStatus(status: number) {
  expect((await fetch(refreshFixture, {
    method: "POST",
    body: JSON.stringify({ status }),
  })).ok).toBe(true);
}

async function refreshRequests() {
  return (await (await fetch(refreshFixture)).json()).requests;
}

test("만료된 토큰을 갱신하면 첫 달력 조회부터 새 토큰을 쓰고 새로고침해도 다시 갱신하지 않는다", async ({ page, context }) => {
  await signIn(context, FAMILY_UUID, expiredAt);
  await setRefreshStatus(200);

  await page.goto(calendar);
  await expect(page.getByRole("button", { name: /점심 식사/ })).toBeVisible();
  await page.reload();
  await expect(page.getByRole("button", { name: /점심 식사/ })).toBeVisible();
  expect(await refreshRequests()).toBe(1);
});

test("세션 갱신이 503으로 실패하면 다음 요청에서 다시 갱신해 달력을 열 수 있다", async ({ page, context }) => {
  await signIn(context, FAMILY_UUID, expiredAt);
  await setRefreshStatus(503);
  expect((await context.request.get("/api/auth/session")).ok()).toBe(true);
  expect(await refreshRequests()).toBe(1);

  await setRefreshStatus(200);
  expect((await context.request.get("/api/auth/session")).ok()).toBe(true);
  await page.goto(calendar);
  await expect(page.getByRole("button", { name: /점심 식사/ })).toBeVisible();
  expect(await refreshRequests()).toBe(2);
});

test("갱신 토큰이 401로 거절되면 로그인 안내를 표시하고 같은 토큰으로 다시 갱신하지 않는다", async ({ page, context }) => {
  await signIn(context, FAMILY_UUID, expiredAt);
  await setRefreshStatus(401);

  await page.goto(calendar);
  await expect(page).toHaveURL(/\/auth\/signin\?error=auth/);
  expect((await context.request.get("/api/auth/session")).ok()).toBe(true);
  expect(await refreshRequests()).toBe(1);
});
