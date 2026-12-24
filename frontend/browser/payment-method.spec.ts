import type { Page } from "@playwright/test";
import { expect, test } from "./fixtures";
import { BACKEND_BASE_URL, FAMILY_UUID } from "./settings";

const surface = '[data-slot="dialog-content"], [data-slot="sheet-content"], [role="alertdialog"]';
/** 공백 없이 이어진 최대 길이 이름. 줄이 바뀌지 않으면 화면이 옆으로 넘친다 */
const LONG_NAME = "아주긴이름의공용생활비카드".repeat(4).slice(0, 50);

async function waitForOpenedSurface(page: Page) {
  await page.locator(surface).last().evaluate((element) =>
    Promise.all(element.getAnimations().map((animation) => animation.finished)),
  );
}

async function expectNoSidewaysOverflow(page: Page) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
}

/** 거래 창이 화면보다 넓어지지 않고 안쪽도 옆으로 밀리지 않는지 본다 */
async function expectSurfaceFits(page: Page) {
  const fits = await page.locator(surface).last().evaluate((element) => {
    const { left, right } = element.getBoundingClientRect();
    return left >= 0 && right <= window.innerWidth && element.scrollWidth <= element.clientWidth;
  });
  expect(fits).toBe(true);
}

for (const colorScheme of ["light", "dark"] as const) {
  test.describe(`${colorScheme} 테마의 결제수단`, () => {
    test.beforeEach(async ({ page }, testInfo) => {
      await page.emulateMedia({ colorScheme });
      if (testInfo.project.name === "mobile") await page.setViewportSize({ width: 360, height: 780 });
    });

    test("거래 창에서 새 결제수단을 추가해 고르고, 내역에서 이름을 보고 거르고, 비울 수 있다", async ({ page, request }, testInfo) => {
      const shot = (name: string) => page.screenshot({ path: testInfo.outputPath(`${name}-${colorScheme}.png`) });
      await request.post(`${BACKEND_BASE_URL}/api/v1/families/${FAMILY_UUID}/payment-methods`, {
        data: { name: LONG_NAME },
      });
      await page.goto("/transactions");
      await expect(page.locator("html")).toHaveAttribute("data-theme", colorScheme);

      const row = page.getByRole("button", { name: /점심 식사/ });
      const select = page.getByRole("combobox", { name: "결제수단(선택)" });
      const save = page.getByRole("button", { name: "지출 수정" });
      await row.click();
      await expect(select).toContainText("선택 안 함");
      await page.getByLabel("메모").fill("점심 식사 회식");

      await select.click();
      const options = page.getByRole("listbox");
      await options.evaluate((element) => Promise.all(element.getAnimations().map((animation) => animation.finished)));
      const optionsBox = await options.boundingBox();
      expect(optionsBox!.x + optionsBox!.width).toBeLessThanOrEqual(page.viewportSize()!.width);
      await shot("form-options");
      await page.getByRole("option", { name: "새 결제수단" }).click();
      const nameInput = page.getByLabel("새 결제수단 이름");
      await expect(nameInput).toBeFocused();
      await nameInput.fill("생활비 카드");
      await expect(save).toBeDisabled();
      await waitForOpenedSurface(page);
      await nameInput.scrollIntoViewIfNeeded();
      await expectSurfaceFits(page);
      await shot("form-naming");
      await nameInput.press("Enter");

      // 추가는 바로 저장하지만 창과 적던 값은 그대로다
      await expect(select).toContainText("생활비 카드");
      await expect(nameInput).toHaveCount(0);
      await expect(page.getByLabel("메모")).toHaveValue("점심 식사 회식");
      await expect(save).toBeEnabled();
      await shot("form-selected");
      await save.click();
      await expect(page.getByRole("heading", { name: "지출 수정" })).toHaveCount(0);
      await expect(row).toContainText("생활비 카드");
      const [{ body }] = await (await request.get(`${BACKEND_BASE_URL}/__test/created-transactions`)).json();
      expect(body).toHaveProperty("paymentMethodUuid");
      expect(body).not.toHaveProperty("clearPaymentMethod");
      await shot("list");

      const summary = page.getByText("카테고리별 지출", { exact: false }).first();
      await expect(summary).toBeVisible();
      if (testInfo.project.name === "mobile") {
        await page.getByRole("button", { name: "필터", exact: true }).click();
        const card = page.getByRole("dialog").getByRole("button", { name: "생활비 카드" });
        await card.click();
        await expect(card).toHaveAttribute("aria-pressed", "true");
        await waitForOpenedSurface(page);
        await card.scrollIntoViewIfNeeded();
        await expectSurfaceFits(page);
        await shot("filter-sheet");
        await page.getByRole("button", { name: "적용" }).click();
      } else {
        await page.getByRole("combobox", { name: "결제수단 필터 선택" }).click();
        await page.getByRole("option", { name: "생활비 카드" }).click();
      }
      await expect(page).toHaveURL(/paymentMethodId=/);
      await expect(page.getByRole("button", { name: /순대국|커피|버스/ })).toHaveCount(0);
      await expect(row).toBeVisible();
      await expect(summary).toHaveCount(0);
      await expectNoSidewaysOverflow(page);
      await shot("filtered");

      await row.click();
      await select.click();
      await page.getByRole("option", { name: LONG_NAME }).click();
      await waitForOpenedSurface(page);
      await select.scrollIntoViewIfNeeded();
      await expectSurfaceFits(page);
      await shot("form-long-name");
      await save.click();
      await expect(page.getByRole("heading", { name: "지출 수정" })).toHaveCount(0);

      await page.goto("/transactions");
      await expect(row).toContainText(LONG_NAME);
      await expectNoSidewaysOverflow(page);
      await shot("list-long-name");

      await row.click();
      await select.click();
      await page.getByRole("option", { name: "선택 안 함" }).click();
      await save.click();
      await expect(page.getByRole("heading", { name: "지출 수정" })).toHaveCount(0);
      await expect(row).not.toContainText(LONG_NAME);
    });

    test("창을 연 사이 고른 결제수단이 삭제되면 저장하지 않고, 적은 메모를 남긴 채 다시 고르게 한다", async ({ page, request }) => {
      const path = `${BACKEND_BASE_URL}/api/v1/families/${FAMILY_UUID}/payment-methods`;
      const { data: cash } = await (await request.post(path, { data: { name: "현금" } })).json();
      await request.post(path, { data: { name: "생활비 카드" } });
      await page.goto("/transactions");
      await page.getByRole("button", { name: /점심 식사/ }).click();
      const select = page.getByRole("combobox", { name: "결제수단(선택)" });
      await select.click();
      await page.getByRole("option", { name: "현금" }).click();
      await page.getByLabel("메모").fill("점심 식사 회식");
      await request.delete(`${path}/${cash.uuid}`);
      await page.getByRole("button", { name: "지출 수정" }).click();

      await expect(page.getByRole("dialog").getByText("고른 결제수단이 삭제됐어요. 다른 결제수단을 골라 주세요")).toBeVisible();
      await expect(select).toContainText("선택 안 함");
      await expect(page.getByLabel("메모")).toHaveValue("점심 식사 회식");
      await select.click();
      await expect(page.getByRole("option", { name: "현금" })).toHaveCount(0);
      await page.getByRole("option", { name: "생활비 카드" }).click();
      await page.getByRole("button", { name: "지출 수정" }).click();
      await expect(page.getByRole("heading", { name: "지출 수정" })).toHaveCount(0);
      await expect(page.getByRole("button", { name: /점심 식사 회식/ })).toContainText("생활비 카드");
    });

    test("다른 이유로 저장에 실패해도 고른 결제수단이 남아 다시 저장된다", async ({ page, request }) => {
      const familyPath = `${BACKEND_BASE_URL}/api/v1/families/${FAMILY_UUID}`;
      await request.post(`${familyPath}/payment-methods`, { data: { name: "생활비 카드" } });
      await page.goto("/transactions");
      const row = page.getByRole("button", { name: /점심 식사/ });
      await row.click();
      const select = page.getByRole("combobox", { name: "결제수단(선택)" });
      await select.click();
      await page.getByRole("option", { name: "생활비 카드" }).click();

      // 창을 연 사이 다른 구성원이 환급을 적어, 줄인 결제 금액이 거절된다
      const { data } = await (await request.get(`${familyPath}/expenses`)).json();
      const expense = data.items.find((item: { description: string }) => item.description === "점심 식사");
      await request.put(`${familyPath}/expenses/${expense.uuid}`, {
        data: { refundAmount: 99000, refundedOn: "2026-10-01", amount: 99000 },
      });
      const save = page.getByRole("button", { name: "지출 수정" });
      await save.click();
      await expect(page.getByText("환급액은 결제 금액보다 클 수 없습니다")).toBeVisible();
      await expect(save).toBeEnabled();
      await expect(select).toContainText("생활비 카드");

      await request.put(`${familyPath}/expenses/${expense.uuid}`, { data: { refundAmount: 0 } });
      await save.click();
      await expect(page.getByRole("heading", { name: "지출 수정" })).toHaveCount(0);
      await expect(row).toContainText("생활비 카드");
    });

    test("메뉴의 결제수단 화면에서 추가하고 이름을 바꾸고 확인을 거쳐 삭제한다", async ({ page }, testInfo) => {
      const shot = (name: string) => page.screenshot({ path: testInfo.outputPath(`${name}-${colorScheme}.png`) });
      await page.goto("/menu");
      await shot("menu");
      await page.getByRole("link", { name: "결제수단", exact: true }).click();
      await expect(page.getByText("등록된 결제수단이 없습니다")).toBeVisible();
      await shot("manage-empty");

      const items = page.getByRole("list", { name: "결제수단 목록" }).getByRole("listitem");
      for (const name of ["현금", LONG_NAME]) {
        await page.getByRole("button", { name: "결제수단 추가" }).click();
        await waitForOpenedSurface(page);
        await page.getByRole("textbox", { name: "이름" }).fill(name);
        await expectSurfaceFits(page);
        await shot("manage-add");
        await page.getByRole("button", { name: "저장" }).click();
        await expect(items.filter({ hasText: name })).toHaveCount(1);
      }
      await expectNoSidewaysOverflow(page);
      await shot("manage-list");

      await page.getByRole("button", { name: `${LONG_NAME} 이름 변경` }).click();
      await page.getByRole("textbox", { name: "이름" }).fill("현금");
      await page.getByRole("button", { name: "저장" }).click();
      await expect(page.getByText("같은 이름의 결제수단이 있습니다")).toBeVisible();
      await page.getByRole("textbox", { name: "이름" }).fill("공용 카드");
      await page.getByRole("button", { name: "저장" }).click();
      await expect(items).toHaveText(["공용 카드", "현금"]);

      await page.getByRole("button", { name: "현금 삭제" }).click();
      await waitForOpenedSurface(page);
      await shot("manage-delete");
      await page.getByRole("button", { name: "삭제", exact: true }).click();
      await expect(items).toHaveText(["공용 카드"]);
    });
  });
}
