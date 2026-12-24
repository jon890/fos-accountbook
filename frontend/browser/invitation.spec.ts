import { expect, test } from "./fixtures";

const INVITE_PATH = "/invite/BrowserInviteToken0123456789abcd";

test("백엔드가 만든 초대 링크를 열면 초대 수락 화면이 보인다", async ({ page }) => {
  await page.goto(INVITE_PATH);

  await expect(page).toHaveURL(INVITE_PATH);
  await expect(page.getByRole("button", { name: "초대 수락하기" })).toBeVisible();
});

test("로그인하지 않고 초대 링크를 열면 돌아올 주소를 갖고 로그인 화면으로 간다", async ({ page, context }) => {
  await context.clearCookies();
  await page.goto(INVITE_PATH);

  const url = new URL(page.url());
  expect(url.pathname).toBe("/auth/signin");
  expect(url.searchParams.get("callbackUrl")).toBe(INVITE_PATH);
});
