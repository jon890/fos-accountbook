import { expect, test } from "./fixtures";
import { BACKEND_BASE_URL, FAMILY_UUID } from "./settings";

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

test("결제 금액이 소수인 지출도 환급을 적어 저장하고, 저장에 실패하면 적은 환급이 칸에 남는다", async ({ page, request }) => {
  const expensesPath = `${BACKEND_BASE_URL}/api/v1/families/${FAMILY_UUID}/expenses`;
  const { data } = await (await request.get(expensesPath)).json();
  const lunch = data.items.find((item: { description: string }) => item.description === "점심 식사");
  await request.put(`${expensesPath}/${lunch.uuid}`, { data: { amount: 155610.5 } });
  await page.goto("/transactions");
  await page.getByRole("button", { name: /점심 식사/ }).click();
  const refundInput = page.getByLabel("환급받은 금액(선택)");
  await refundInput.fill("10000");

  // Enter 는 숫자 칸에 포커스를 둔 채 저장한다. 실패 뒤 폼이 초기화돼도 칸이 비지 않아야 한다
  await request.post(`${BACKEND_BASE_URL}/__test/reject-expense-update`);
  await refundInput.press("Enter");
  await expect(page.getByText("환급액은 결제 금액보다 클 수 없습니다")).toBeVisible();
  await expect(refundInput).toHaveValue("10000");

  await page.getByRole("button", { name: "지출 수정" }).click();
  await expect(page.getByRole("heading", { name: "지출 수정" })).toHaveCount(0);
  const writes = await (await request.get(`${BACKEND_BASE_URL}/__test/created-transactions`)).json();
  expect(writes.at(-1).body).toMatchObject({ amount: 155610.5, refundAmount: 10000 });
});

// 세탁 세제의 18:00Z는 한국 시간의 다음 날이다. 당일 실부담은
// UTC fixture의 16,200원과 달라도 점심 식사 환급만큼만 줄어야 한다.
test.describe("한국 시간의 날짜 그룹", () => {
  test.use({ timezoneId: "Asia/Seoul" });
  test("전액 환급은 당일 합계와 0원을 정확히 표시한다", async ({ page, request }) => {
    await page.goto("/transactions");
    const row = page.getByRole("button", { name: /점심 식사/ });
    const dayTotal = page.locator('a[href="/calendar?month=2026-10&date=2026-10-01"]');
    await expect(dayTotal).toContainText("₩13,900");
    await row.click();
    await page.getByLabel("환급받은 금액(선택)").fill("12500");
    await page.getByRole("button", { name: "지출 수정" }).click();
    await expect(page.getByRole("heading", { name: "지출 수정" })).toHaveCount(0);
    await expect(row).toContainText("12,500원 중 12,500원 환급");
    await expect(row.getByText("₩0", { exact: true })).toHaveClass(/text-workspace-ink/);
    await expect(dayTotal).toContainText("₩1,400");
    const updates = await (await request.get(`${BACKEND_BASE_URL}/__test/created-transactions`)).json();
    expect(updates.at(-1).body).toMatchObject({ amount: 12500, refundAmount: 12500 });
  });
});
