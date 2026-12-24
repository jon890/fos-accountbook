import type { APIRequestContext, Page } from "@playwright/test";
import { expect, signIn, test } from "./fixtures";
import { BACKEND_BASE_URL } from "./settings";

const FAMILY_NAME = "브라우저 테스트 가족";

async function prepareBackend(request: APIRequestContext, state: "second-family" | "no-family") {
  const response = await request.post(`${BACKEND_BASE_URL}/__test/${state}`);
  expect(response.ok()).toBe(true);
}

function familySelect(page: Page) {
  return page.getByRole("combobox", { name: "가족 선택" });
}

test("헤더에서 가족을 바꾸면 새로고침 뒤에도 바꾼 가족이 유지된다", async ({ page, request }, testInfo) => {
  test.skip(testInfo.project.name !== "desktop", "헤더의 가족 선택 상자는 데스크톱에만 있다");
  await prepareBackend(request, "second-family");
  await page.goto("/calendar");
  await expect(familySelect(page)).toHaveText(FAMILY_NAME);

  await familySelect(page).click();
  await page.getByRole("option", { name: "두 번째 가족" }).click();
  await expect(familySelect(page)).toBeEnabled();
  await expect(familySelect(page)).toHaveText("두 번째 가족");
  await page.reload();

  await expect(familySelect(page)).toHaveText("두 번째 가족");
});

test("가족이 없던 사용자가 초대를 수락하면 그 가족의 달력이 열린다", async ({ page, context, request }, testInfo) => {
  await prepareBackend(request, "no-family");
  await signIn(context, null);
  await page.goto("/invite/BrowserInviteToken0123456789abcd");

  await page.getByRole("button", { name: "초대 수락하기" }).click();

  await expect(page).toHaveURL(/\/calendar/);
  await expect(page.getByRole("heading", { name: /년.*월/ })).toBeVisible();
  if (testInfo.project.name === "desktop") {
    await expect(familySelect(page)).toHaveText(FAMILY_NAME);
  }
});

test("가족이 없던 사용자가 가족을 만들면 그 가족의 달력이 열린다", async ({ page, context, request }, testInfo) => {
  await prepareBackend(request, "no-family");
  await signIn(context, null);
  await page.goto("/families/create");

  await page.getByLabel("가족 이름").fill(FAMILY_NAME);
  await page.getByRole("button", { name: "가족 만들기" }).click();

  await expect(page).toHaveURL(/\/calendar/);
  await expect(page.getByRole("heading", { name: /년.*월/ })).toBeVisible();
  if (testInfo.project.name === "desktop") {
    await expect(familySelect(page)).toHaveText(FAMILY_NAME);
  }
});

test("초대를 수락한 뒤 화면 새로 받기 요청이 끊겨도 가족 만들기로 가지 않고 달력이 열린다", async ({ page, context, request }) => {
  await prepareBackend(request, "no-family");
  await signIn(context, null);
  let isSessionUpdated = false;
  let refreshActionId: string | undefined;
  let abortedCount = 0;
  await page.route("**/*", async (route) => {
    const current = route.request();
    const actionId = current.headers()["next-action"];
    if (current.method() === "POST" && current.url().includes("/api/auth/session")) {
      isSessionUpdated = true;
    }
    // 세션을 갱신한 뒤 처음 부르는 Server Action 이 화면 새로 받기다
    if (isSessionUpdated && actionId) {
      refreshActionId ??= actionId;
    }
    if (actionId && actionId === refreshActionId) {
      abortedCount += 1;
      await route.abort();
      return;
    }
    await route.fallback();
  });
  await page.goto("/invite/BrowserInviteToken0123456789abcd");
  // 헤더의 달력 링크를 「가족 없음」 상태로 미리 받을 때까지 기다린다
  await page.waitForLoadState("networkidle");

  await page.getByRole("button", { name: "초대 수락하기" }).click();

  await expect(page).toHaveURL(/\/calendar/);
  await expect(page.getByRole("heading", { name: /년.*월/ })).toBeVisible();
  expect(abortedCount).toBe(1);
});
