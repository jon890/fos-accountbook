import { expect, type APIRequestContext, type BrowserContext, type Page } from "@playwright/test";
import { test } from "../browser/fixtures";
import { SECOND_FAMILY_UUID } from "../browser/settings";
import { FAMILY_BACKEND_BASE_URL, SLOW_WEB_BASE_URL } from "./settings";

const SECOND_FAMILY_NAME = "두 번째 가족";
const isMobile = (page: Page) => page.viewportSize()!.width < 768;

interface Scenario {
  name: string;
  path: string;
  write: { method: string; resource: string };
  submit: (page: Page) => Promise<void>;
}

const scenarios: Scenario[] = [
  {
    name: "지출 등록",
    path: "/transactions",
    write: { method: "POST", resource: "expenses" },
    submit: async (page) => {
      await page.getByRole("button", { name: "거래 추가" }).click();
      await enterAmount(page);
      await page.getByRole("radio", { name: "식비" }).click();
      await page.getByRole("button", { name: "지출 추가" }).click();
      await expect(page.getByRole("heading", { name: "거래 추가" })).toHaveCount(0);
    },
  },
  {
    name: "지출 수정",
    path: "/transactions",
    write: { method: "PUT", resource: "expenses" },
    submit: async (page) => {
      await page.getByRole("button", { name: /두 번째 가족 점심/ }).click();
      await page.getByRole("radio", { name: "교통 예산 제외" }).click();
      await page.getByRole("button", { name: "지출 수정" }).click();
      await expect(page.getByRole("heading", { name: "지출 수정" })).toHaveCount(0);
    },
  },
  {
    name: "수입 등록",
    path: "/transactions?tab=incomes",
    write: { method: "POST", resource: "incomes" },
    submit: async (page) => {
      await page.getByRole("button", { name: "거래 추가" }).click();
      await page.getByRole("radio", { name: "수입", exact: true }).click();
      await enterAmount(page);
      await page.getByRole("radio", { name: "급여" }).click();
      await page.getByRole("button", { name: "수입 추가" }).click();
      await expect(page.getByRole("heading", { name: "거래 추가" })).toHaveCount(0);
    },
  },
  {
    name: "수입 수정",
    path: "/transactions?tab=incomes",
    write: { method: "PUT", resource: "incomes" },
    submit: async (page) => {
      await page.getByRole("button", { name: /두 번째 가족 월급/ }).click();
      await page.getByRole("button", { name: "수입 수정" }).click();
      await expect(page.getByRole("heading", { name: "수입 수정" })).toHaveCount(0);
    },
  },
  {
    name: "카테고리 등록",
    path: "/categories",
    write: { method: "POST", resource: "categories" },
    submit: async (page) => {
      await page.getByRole("button", { name: "카테고리 추가" }).click();
      await page.getByLabel("카테고리 이름 *").fill("간식");
      await page.getByRole("button", { name: "추가", exact: true }).click();
      await expect(page.getByRole("heading", { name: "카테고리 추가" })).toHaveCount(0);
    },
  },
];

test.beforeEach(async ({ request }) => {
  await request.post(`${FAMILY_BACKEND_BASE_URL}/__test/second-family`);
  await request.delete(`${FAMILY_BACKEND_BASE_URL}/__test/writes`);
  await setDelay(request, 0);
});

for (const delayMs of [200, 800, 2000]) {
  for (const scenario of scenarios) {
    test(`화면 응답이 ${delayMs / 1000}초 늦어도 ${scenario.name}은 화면의 가족에 저장된다`, async ({ page, request }) => {
      await setDelay(request, delayMs);
      await page.goto(scenario.path);

      await switchToSecondFamily(page);
      // 전환 전에 떠난 화면 요청의 응답이 모두 도착할 때까지 기다린다
      await page.waitForTimeout(delayMs + 300);
      expect((await getDelay(request)).delayedCount).toBeGreaterThan(0);
      await scenario.submit(page);

      expect(await getWrites(request)).toEqual([
        { ...scenario.write, familyUuid: SECOND_FAMILY_UUID },
      ]);
      await expectSecondFamilyShown(page);
    });
  }
}

test("다른 탭에서 가족을 바꾸면 열어 둔 화면도 그 가족으로 바뀌고 그 가족에 저장된다", async ({ page, context, request }) => {
  await page.goto("/transactions?categoryId=33333333-3333-4333-8333-333333333333");
  await expect(page.getByRole("button", { name: /점심 식사/ })).toBeVisible();

  await switchInOtherTab(context);

  // 이전 가족의 카테고리 필터가 남으면 새 가족의 내역이 비어 보인다
  await expect(page).toHaveURL(/\/transactions$/);
  await expect(page.getByRole("button", { name: /두 번째 가족 점심/ })).toBeVisible();
  await scenarios[0].submit(page);
  expect(await getWrites(request)).toEqual([
    { ...scenarios[0].write, familyUuid: SECOND_FAMILY_UUID },
  ]);
});

test("이전 가족에서 적던 지출은 다른 탭에서 가족을 바꾸면 저장하지 않고 알린다", async ({ page, context, request }) => {
  await page.goto("/transactions");
  await page.getByRole("button", { name: "거래 추가" }).click();
  await enterAmount(page);
  await page.getByRole("radio", { name: "식비" }).click();

  await switchInOtherTab(context);
  await page.getByRole("button", { name: "지출 추가" }).click();

  await expect(page.getByText("카테고리를 찾을 수 없습니다")).toBeVisible();
  expect(await getWrites(request)).toEqual([]);
});

async function switchInOtherTab(context: BrowserContext) {
  const otherTab = await context.newPage();
  await otherTab.goto("/calendar");
  await switchToSecondFamily(otherTab);
}

async function enterAmount(page: Page) {
  if (isMobile(page)) {
    await page.getByRole("button", { name: "1", exact: true }).click();
    await page.getByRole("button", { name: "영영" }).click();
    return;
  }
  await page.locator('input[aria-label="금액 직접 입력"]').fill("1200");
}

async function switchToSecondFamily(page: Page) {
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

/** 저장한 뒤의 화면과 새로 연 화면이 모두 두 번째 가족인지 본다. */
async function expectSecondFamilyShown(page: Page) {
  if (!isMobile(page)) {
    await expect(page.getByRole("combobox", { name: "가족 선택" })).toHaveText(SECOND_FAMILY_NAME);
  }
  await page.goto("/transactions");
  await expect(page.getByRole("button", { name: /두 번째 가족 점심/ })).toBeVisible();
}

async function setDelay(request: APIRequestContext, ms: number) {
  await request.post(`${SLOW_WEB_BASE_URL}/__slow?ms=${ms}`);
}

async function getDelay(request: APIRequestContext): Promise<{ delayedCount: number }> {
  return (await request.get(`${SLOW_WEB_BASE_URL}/__slow`)).json();
}

async function getWrites(request: APIRequestContext): Promise<unknown[]> {
  return (await request.get(`${FAMILY_BACKEND_BASE_URL}/__test/writes`)).json();
}
