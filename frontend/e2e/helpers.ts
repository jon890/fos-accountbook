import { expect, type APIRequestContext, type BrowserContext, type Page } from "@playwright/test";
import { FAMILY_BACKEND_BASE_URL, SLOW_WEB_BASE_URL } from "./settings";

export const SECOND_FAMILY_NAME = "두 번째 가족";
export const FAMILY_CHANGED_NOTICE = /다른 곳에서 가족을 바꿔 저장하지 않았습니다/;

export const isMobile = (page: Page) => page.viewportSize()!.width < 768;

/** 두 번째 가족을 만들고, 기록한 쓰기와 응답 지연을 지운다. */
export async function resetFamilyBackend(request: APIRequestContext) {
  await request.post(`${FAMILY_BACKEND_BASE_URL}/__test/second-family`);
  await request.delete(`${FAMILY_BACKEND_BASE_URL}/__test/writes`);
  await setDelay(request, 0);
}

export async function switchInOtherTab(context: BrowserContext) {
  const otherTab = await context.newPage();
  await otherTab.goto("/calendar");
  await switchToSecondFamily(otherTab);
}

export async function enterAmount(page: Page) {
  if (isMobile(page)) {
    await page.getByRole("button", { name: "1", exact: true }).click();
    await page.getByRole("button", { name: "영영" }).click();
    return;
  }
  await page.locator('input[aria-label="금액 직접 입력"]').fill("1200");
}

export async function switchToSecondFamily(page: Page) {
  if (isMobile(page)) {
    await page.locator("header").getByRole("button").last().click();
    await page.getByRole("menuitem", { name: "가족 전환" }).click();
    await page.getByRole("button", { name: SECOND_FAMILY_NAME }).click();
    await expect(page.getByRole("heading", { name: "가족 전환" })).toHaveCount(0);
    return;
  }
  await page.getByRole("combobox", { name: "가족 선택" }).click();
  await page.getByRole("option", { name: SECOND_FAMILY_NAME }).click();
  await expect(page.getByRole("combobox", { name: "가족 선택" })).toBeEnabled();
  await expect(page.getByRole("combobox", { name: "가족 선택" })).toHaveText(SECOND_FAMILY_NAME);
}

export async function setDelay(request: APIRequestContext, ms: number) {
  await request.post(`${SLOW_WEB_BASE_URL}/__slow?ms=${ms}`);
}

export async function getDelay(request: APIRequestContext): Promise<{ delayedCount: number }> {
  return (await request.get(`${SLOW_WEB_BASE_URL}/__slow`)).json();
}

export async function getWrites(request: APIRequestContext): Promise<unknown[]> {
  return (await request.get(`${FAMILY_BACKEND_BASE_URL}/__test/writes`)).json();
}
