import type { Page, TestInfo } from "@playwright/test";
import { BACKEND_BASE_URL, FAMILY_UUID } from "./settings";
import { expect, test } from "./fixtures";

const SALARY_CATEGORY_UUID = "33333333-3333-4333-8333-333333333334";
const RECURRING_INCOMES_PATH = `/api/v1/families/${FAMILY_UUID}/recurring-incomes`;

async function enterAmount(page: Page, testInfo: TestInfo, digits: string) {
  await page.getByLabel("금액 0원").click();
  if (testInfo.project.name === "mobile") {
    for (const digit of digits) {
      await page.getByRole("button", { name: digit, exact: true }).click();
    }
  } else {
    await page.keyboard.type(digits);
  }
}

async function recordedRequests(request: import("@playwright/test").APIRequestContext) {
  const response = await request.get(`${BACKEND_BASE_URL}/__test/created-transactions`);
  expect(response.ok()).toBe(true);
  return (await response.json()) as { path: string; method?: string; body: unknown }[];
}

async function seedSalary(request: import("@playwright/test").APIRequestContext) {
  const response = await request.post(`${BACKEND_BASE_URL}${RECURRING_INCOMES_PATH}`, {
    data: {
      name: "월급",
      amount: 3200000,
      categoryUuid: SALARY_CATEGORY_UUID,
      schedule: { kind: "DAY_OF_MONTH", dayOfMonth: 25 },
    },
  });
  expect(response.ok()).toBe(true);
}

test("거래 추가의 정기 등록에서 월급을 등록하면 정기 등록 탭의 수입 쪽에 이번 달 처리 여부와 함께 보인다", async ({ page, request }, testInfo) => {
  await page.goto("/transactions?tab=recurring&kind=income");
  await expect(page.getByText("등록된 정기 수입이 없습니다")).toBeVisible();

  await page.getByRole("button", { name: "거래 추가" }).click();
  await page.getByRole("radio", { name: "정기 등록", exact: true }).click();
  await page
    .getByRole("radiogroup", { name: "정기 등록 종류" })
    .getByRole("radio", { name: "수입", exact: true })
    .click();

  await enterAmount(page, testInfo, "3200000");
  await expect(page.getByRole("radio", { name: "식비" })).toHaveCount(0);
  await page.getByRole("radio", { name: "급여" }).click();
  await page.getByLabel(/^이름/).fill("월급");
  await page.getByLabel(/매월 기록일/).fill("25");
  await page.getByRole("button", { name: "정기 수입 추가" }).click();

  await expect(page.getByRole("heading", { name: "거래 추가" })).toHaveCount(0);
  const row = page.getByRole("button", { name: /월급/ });
  await expect(row).toContainText("매월 25일");
  await expect(row).toContainText(/\d+월 기록 전/);
  expect(await recordedRequests(request)).toEqual([
    expect.objectContaining({
      path: RECURRING_INCOMES_PATH,
      method: "POST",
      body: {
        name: "월급",
        amount: 3200000,
        categoryUuid: SALARY_CATEGORY_UUID,
        schedule: { kind: "DAY_OF_MONTH", dayOfMonth: 25 },
      },
    }),
  ]);
});

test("정기 수입은 말일로 바꾸고 종료할 수 있다", async ({ page, request }) => {
  await seedSalary(request);
  await page.goto("/transactions?tab=recurring&kind=income");

  await page.getByRole("button", { name: /월급/ }).click();
  await expect(page.getByRole("heading", { name: "정기 수입 수정" })).toBeVisible();
  await page.getByRole("switch", { name: "매월 말일" }).click();
  await expect(page.getByText("일정을 바꾸면 내일부터 새 날짜가 적용돼요")).toBeVisible();
  await page.getByRole("button", { name: "정기 수입 수정" }).click();

  await expect(page.getByRole("heading", { name: "정기 수입 수정" })).toHaveCount(0);
  await expect(page.getByRole("button", { name: /월급/ })).toContainText("매월 말일");

  await page.getByRole("button", { name: /월급/ }).click();
  await page.getByRole("button", { name: "종료", exact: true }).click();
  await expect(page.getByText("이 정기 수입을 종료할까요? 이미 기록된 수입은 그대로 남아요.")).toBeVisible();
  await page.getByRole("alertdialog").getByRole("button", { name: "종료", exact: true }).click();

  await expect(page.getByText("등록된 정기 수입이 없습니다")).toBeVisible();
  const requests = await recordedRequests(request);
  expect(requests.map(({ method, body }) => ({ method, body }))).toEqual([
    { method: "POST", body: expect.anything() },
    { method: "PUT", body: { schedule: { kind: "LAST_DAY" } } },
    { method: "DELETE", body: null },
  ]);
});

test("메뉴의 정기 등록과 분석의 고정지출 링크는 기존 반복 지출을 열고 수입 쪽으로 바꿀 수 있다", async ({ page }) => {
  await page.goto("/menu");
  await page.getByRole("main").getByRole("link", { name: "정기 등록" }).click();
  await expect(page).toHaveURL(/\/transactions\?tab=recurring$/);
  await expect(page.getByRole("tab", { name: "정기 등록" })).toHaveAttribute("aria-selected", "true");
  const kindTabs = page.getByRole("tablist", { name: "정기 등록 종류" });
  await expect(kindTabs.getByRole("tab", { name: "지출" })).toHaveAttribute("aria-selected", "true");
  await expect(page.getByRole("button", { name: /월세/ })).toContainText("매월 25일");

  await kindTabs.getByRole("tab", { name: "수입" }).click();
  await expect(page).toHaveURL(/kind=income/);
  await expect(page.getByText("등록된 정기 수입이 없습니다")).toBeVisible();

  await page.goto("/analytics");
  await page.getByRole("main").getByRole("link", { name: /이달 고정비/ }).click();
  await expect(page).toHaveURL(/\/transactions\?tab=recurring$/);
  await expect(page.getByRole("button", { name: /월세/ })).toBeVisible();
});

test("알림 목록은 반복 수입 자동 기록 알림을 건수만으로 보인다", async ({ page, request }) => {
  const response = await request.post(`${BACKEND_BASE_URL}/__test/recurring-income-notification`);
  expect(response.ok()).toBe(true);

  await page.goto("/notifications");

  await expect(page.getByText("오늘 반복 수입 2건이 자동으로 기록되었습니다.")).toBeVisible();
  await expect(page.getByText("식비 예산이 80%를 넘었습니다")).toBeVisible();
});
