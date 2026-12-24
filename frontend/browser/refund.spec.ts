import { expect, test } from "./fixtures";
import { BACKEND_BASE_URL } from "./settings";

const surface = '[data-slot="dialog-content"], [data-slot="sheet-content"]';

for (const colorScheme of ["light", "dark"] as const) {
  test(`${colorScheme} 테마에서 환급을 적으면 목록이 실부담액을 보이고, 지우면 처음과 같아진다`, async ({ page, request }, testInfo) => {
    await page.emulateMedia({ colorScheme });
    await page.goto("/transactions");
    await expect(page.locator("html")).toHaveAttribute("data-theme", colorScheme);

    const row = page.getByRole("button", { name: /점심 식사/ });
    const dayTotal = page.locator('a[href^="/calendar?month="]').first();
    const rowBefore = await row.innerText();
    await expect(dayTotal).toContainText("₩16,200");

    await row.click();
    const refundInput = page.getByLabel("환급받은 금액(선택)");
    await expect(refundInput).toHaveValue("");
    await expect(page.getByLabel("환급받은 날짜")).toHaveCount(0);

    await refundInput.fill("12501");
    await expect(page.getByText("환급액은 결제 금액보다 클 수 없어요")).toBeVisible();
    await expect(page.getByRole("button", { name: "지출 수정" })).toBeDisabled();

    await refundInput.fill("10000");
    const koreanToday = new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Seoul" }).format(new Date());
    await expect(page.getByLabel("환급받은 날짜")).toHaveValue(koreanToday);
    await page.locator(surface).evaluate((element) =>
      Promise.all(element.getAnimations().map((animation) => animation.finished)),
    );
    await refundInput.scrollIntoViewIfNeeded();
    await page.screenshot({ path: testInfo.outputPath(`refund-form-${colorScheme}.png`) });

    await page.getByRole("button", { name: "지출 수정" }).click();
    await expect(page.getByRole("heading", { name: "지출 수정" })).toHaveCount(0);

    await expect(row).toContainText("₩2,500");
    await expect(row).toContainText("12,500원 중 10,000원 환급");
    await expect(dayTotal).toContainText("₩6,200");
    expect(await page.evaluate(() => document.body.scrollWidth <= window.innerWidth)).toBe(true);
    await row.scrollIntoViewIfNeeded();
    await page.screenshot({ path: testInfo.outputPath(`refund-list-${colorScheme}.png`) });

    const updates = await request.get(`${BACKEND_BASE_URL}/__test/created-transactions`);
    const [{ body }] = await updates.json();
    expect(body).toMatchObject({ amount: 12500, refundAmount: 10000, refundedOn: koreanToday });
    expect(body).not.toHaveProperty("date");

    await page.goto("/transactions?amountMin=3000");
    await expect(row).toHaveCount(0);
    await page.goto("/transactions?amountMin=2500");
    await row.click();
    await refundInput.fill("");
    await page.getByRole("button", { name: "지출 수정" }).click();
    await expect(page.getByRole("heading", { name: "지출 수정" })).toHaveCount(0);

    await page.goto("/transactions");
    await expect(row).toContainText("₩12,500");
    expect(await row.innerText()).toBe(rowBefore);
  });
}
