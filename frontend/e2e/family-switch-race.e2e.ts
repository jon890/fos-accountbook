import { expect, type Page } from "@playwright/test";
import { test } from "../browser/fixtures";
import { SECOND_FAMILY_UUID } from "../browser/settings";
import {
  enterAmount,
  FAMILY_CHANGED_NOTICE,
  getDelay,
  getWrites,
  isMobile,
  resetFamilyBackend,
  SECOND_FAMILY_NAME,
  setDelay,
  switchInOtherTab,
  switchToSecondFamily,
} from "./helpers";

/**
 * CI 는 0.8초만 돌린다. 결함이 있던 코드가 0.8초와 2초에서는 매번, 0.2초에서는 가끔 실패했다.
 * 세 지연을 모두 돌리면 CI 가 몇 분 늘지만 0.8초가 놓치는 경우를 더 잡지 못한다.
 */
const DELAYS_MS = process.env.CI ? [800] : [200, 800, 2000];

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
  await resetFamilyBackend(request);
});

for (const delayMs of DELAYS_MS) {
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

  await expect(page.getByText(FAMILY_CHANGED_NOTICE)).toBeVisible();
  expect(await getWrites(request)).toEqual([]);
});

test("할부를 적는 중에 창 뒤의 화면이 새 가족으로 바뀌어도 저장하지 않고 알린다", async ({ page, context, request }) => {
  await page.goto("/transactions?tab=installments");
  await page.getByRole("button", { name: "할부 추가" }).click();
  await page.getByLabel("이름").fill("냉장고");
  await page.getByLabel("총 금액 (원)").fill("1200000");
  await page.getByLabel("할부 개월").fill("12");

  await switchInOtherTab(context);
  await expect(page.getByText("두 번째 가족 노트북")).toBeVisible();
  await page.getByRole("button", { name: "저장" }).click();

  await expect(page.getByText(FAMILY_CHANGED_NOTICE)).toBeVisible();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  expect(await getWrites(request)).toEqual([]);
});

/** 저장한 뒤의 화면과 새로 연 화면이 모두 두 번째 가족인지 본다. */
async function expectSecondFamilyShown(page: Page) {
  if (!isMobile(page)) {
    await expect(page.getByRole("combobox", { name: "가족 선택" })).toHaveText(SECOND_FAMILY_NAME);
  }
  await page.goto("/transactions");
  await expect(page.getByRole("button", { name: /두 번째 가족 점심/ })).toBeVisible();
}
