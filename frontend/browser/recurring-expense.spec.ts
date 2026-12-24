import type { APIRequestContext, Page } from "@playwright/test";
import { expect, test } from "./fixtures";
import { BACKEND_BASE_URL, FAMILY_UUID } from "./settings";

const RECURRING_EXPENSES_PATH = `/api/v1/families/${FAMILY_UUID}/recurring-expenses`;
const surface = '[data-slot="dialog-content"], [data-slot="sheet-content"]';

interface Pending {
  recurringExpenseUuid: string;
  yearMonth: string;
  dueDate: string;
}

async function addPending(request: APIRequestContext): Promise<Pending> {
  const response = await request.post(`${BACKEND_BASE_URL}/__test/pending-recurring-expense`);
  return (await response.json()).data;
}

async function lastWrite(request: APIRequestContext) {
  const writes = await (await request.get(`${BACKEND_BASE_URL}/__test/created-transactions`)).json();
  return writes.at(-1);
}

async function waitForOpenedSurface(page: Page) {
  await page.locator(surface).last().evaluate((element) =>
    Promise.all(element.getAnimations().map((animation) => animation.finished)),
  );
}

/** 화면과 열린 창이 옆으로 넘치지 않는지 본다 */
async function expectNoSidewaysOverflow(page: Page) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  for (const opened of await page.locator(surface).all()) {
    expect(await opened.evaluate((element) => element.scrollWidth <= element.clientWidth)).toBe(true);
  }
}

for (const colorScheme of ["light", "dark"] as const) {
  test.describe(`${colorScheme} 테마의 정기 지출`, () => {
    test.beforeEach(({ page }) => page.emulateMedia({ colorScheme }));

    test("달을 골라 말일, 확인하고 기록으로 등록하고, 일정을 고치면 바꾼 값만 보낸다", async ({ page, request }, testInfo) => {
      const shot = (name: string) => page.screenshot({ path: testInfo.outputPath(`${name}-${colorScheme}.png`) });
      await page.goto("/transactions?tab=recurring");
      await expect(page.locator("html")).toHaveAttribute("data-theme", colorScheme);
      await page.getByRole("button", { name: "거래 추가" }).click();
      await page.getByRole("radio", { name: "정기 등록", exact: true }).click();
      const save = page.getByRole("button", { name: "정기 지출 추가" });
      await page.getByRole("button", { name: "+10,000" }).click();
      await page.getByRole("radio", { name: "생활" }).click();
      await page.getByLabel(/^이름/).fill("자동차보험");
      await page.getByRole("radio", { name: "달 고르기" }).click();
      await page.getByRole("switch", { name: "말일" }).click();
      await expect(save).toBeDisabled();
      await expect(page.getByText("납부하는 달을 하나 이상 골라 주세요")).toBeVisible();

      await page.getByRole("button", { name: "12월" }).click();
      await page.getByRole("button", { name: "6월" }).click();
      await page.getByRole("radio", { name: "확인하고 기록" }).click();
      await waitForOpenedSurface(page);
      await expectNoSidewaysOverflow(page);
      await page.getByRole("group", { name: "납부하는 달" }).scrollIntoViewIfNeeded();
      await shot("form");
      await save.click();

      await expect(page.getByRole("heading", { name: "거래 추가" })).toHaveCount(0);
      expect(await lastWrite(request)).toMatchObject({
        path: RECURRING_EXPENSES_PATH,
        body: { name: "자동차보험", amount: 10000, lastDay: true, payMonths: [6, 12], recordMode: "CONFIRM" },
      });
      const row = page.getByRole("button", { name: /자동차보험/ });
      await expect(row).toContainText("6월, 12월 말일 · 확인하고 기록");
      await expect(row).toContainText("다음 납부부터 적용");

      await row.click();
      await page.getByRole("button", { name: "3월" }).click();
      await expect(page.getByText(/내일부터 적용돼요/)).toBeVisible();
      await page.getByRole("button", { name: "고정지출 수정" }).click();
      await expect(row).toContainText("3월, 6월, 12월 말일");
      const { body } = await lastWrite(request);
      expect(body.payMonths).toEqual([3, 6, 12]);
      expect(body).not.toHaveProperty("lastDay");
      expect(body).not.toHaveProperty("dayOfMonth");
      expect(body).not.toHaveProperty("recordMode");
    });

    test("납부 예정 알림을 누르면 정기 등록 화면의 확인 대기로 가고, 금액을 고쳐 기록한다", async ({ page, request }, testInfo) => {
      const shot = (name: string) => page.screenshot({ path: testInfo.outputPath(`${name}-${colorScheme}.png`) });
      const pending = await addPending(request);
      await page.goto("/notifications");
      await page.getByRole("button", { name: /고정비 납부 예정/ }).click();
      await expect(page).toHaveURL(/\/transactions\?tab=recurring$/);

      const heading = page.getByRole("heading", { name: "확인 대기 1건" });
      await expect(heading).toBeVisible();
      const total = page.getByText(/^\d+월 고정비$/);
      expect((await heading.boundingBox())!.y).toBeLessThan((await total.boundingBox())!.y);
      await expect(page.getByRole("button", { name: /자동차세 .*확인 필요/ })).toBeVisible();
      await expectNoSidewaysOverflow(page);
      await shot("list");

      await page.getByRole("button", { name: /자동차세 .* 납부 확인하고 기록/ }).click();
      const amount = page.getByLabel("낸 금액 (원)");
      await expect(amount).toHaveValue("150000");
      await expect(page.getByLabel("낸 날짜")).toHaveValue(pending.dueDate);
      await amount.fill("155610");
      await waitForOpenedSurface(page);
      await expectNoSidewaysOverflow(page);
      await shot("confirm");
      await page.getByRole("button", { name: "기록", exact: true }).click();

      await expect(page.getByText("고정지출을 기록했어요")).toBeVisible();
      await expect(heading).toHaveCount(0);
      const row = page.getByRole("button", { name: /자동차세/ });
      await expect(row).toContainText("이번 달 반영됨");
      await expect(row).toContainText("₩150,000");
      expect(await lastWrite(request)).toMatchObject({
        path: `${RECURRING_EXPENSES_PATH}/${pending.recurringExpenseUuid}/confirm`,
        body: { yearMonth: pending.yearMonth, amount: 155610, date: pending.dueDate },
      });
    });
  });
}

test("다른 구성원이 먼저 기록한 건을 확인하면 이미 기록했다고 알리고 대기를 지운다", async ({ page, request }) => {
  const { recurringExpenseUuid, yearMonth, dueDate } = await addPending(request);
  await page.goto("/transactions?tab=recurring");
  await page.getByRole("button", { name: /자동차세 .* 납부 확인하고 기록/ }).click();
  await request.post(`${BACKEND_BASE_URL}${RECURRING_EXPENSES_PATH}/${recurringExpenseUuid}/confirm`, {
    data: { yearMonth, amount: 150000, date: dueDate },
  });

  await page.getByRole("button", { name: "기록", exact: true }).click();

  await expect(page.getByText("이미 기록한 항목이에요")).toBeVisible();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  await expect(page.getByRole("heading", { name: /확인 대기/ })).toHaveCount(0);
});

test("정기 지출 등록에 실패해도 고른 종류와 적은 값이 남고, 그대로 다시 저장된다", async ({ page, request }) => {
  const setCategoriesDeleted = (empty: boolean) =>
    request.post(`${BACKEND_BASE_URL}/__test/categories`, { data: { empty } });
  await page.goto("/transactions?tab=recurring");
  await page.getByRole("button", { name: "거래 추가" }).click();
  await page.getByRole("radio", { name: "정기 등록", exact: true }).click();
  await page.getByRole("button", { name: "+10,000" }).click();
  await page.getByRole("radio", { name: "생활" }).click();
  await page.getByLabel(/^이름/).fill("자동차보험");
  await page.getByRole("radio", { name: "달 고르기" }).click();
  await page.getByRole("button", { name: "6월" }).click();
  await page.getByRole("radio", { name: "확인하고 기록" }).click();
  await page.getByLabel(/^납부일/).fill("20");
  // 창을 연 사이 다른 구성원이 카테고리를 지워 등록이 거절된다
  await setCategoriesDeleted(true);
  await page.getByLabel(/^납부일/).press("Enter");

  await expect(page.getByText("고정지출 등록에 실패했습니다")).toBeVisible();
  const save = page.getByRole("button", { name: "정기 지출 추가" });
  await expect(save).toBeEnabled();
  await expect(page.getByLabel(/^이름/)).toHaveValue("자동차보험");
  await expect(page.getByLabel(/^납부일/)).toHaveValue("20");

  await setCategoriesDeleted(false);
  await save.click();
  await expect(page.getByRole("heading", { name: "거래 추가" })).toHaveCount(0);
  expect(await lastWrite(request)).toMatchObject({
    path: RECURRING_EXPENSES_PATH,
    body: { name: "자동차보험", amount: 10000, dayOfMonth: 20, payMonths: [6], recordMode: "CONFIRM" },
  });
});
