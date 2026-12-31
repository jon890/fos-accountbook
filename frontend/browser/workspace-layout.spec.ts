import { expect, test } from "./fixtures";

const routes = [
  ["/calendar?month=2026-10&date=2026-10-01", "calendar"],
  ["/budget", "budget"],
  ["/analytics?period=m3", "analytics"],
  ["/transactions", "transactions"],
  ["/transactions?tab=recurring", "recurring"],
  ["/transactions?tab=installments", "installments"],
  ["/categories", "categories"],
  ["/settings", "settings"],
] as const;

for (const colorScheme of ["light", "dark"] as const) {
  test(`${colorScheme}: 공통 작업 공간의 경로, 폭과 탐색 계약`, async ({ page }, testInfo) => {
    test.setTimeout(180_000);
    await page.emulateMedia({ colorScheme, reducedMotion: "reduce" });
    const desktop = testInfo.project.name === "desktop";
    await page.setViewportSize(desktop ? { width: 1280, height: 900 } : { width: 320, height: 844 });
    for (const [route, view] of routes) {
      await page.goto(route);
      const visibleView = page.locator(`[data-workspace-view="${view}"]:visible`);
      await expect(visibleView).toHaveCount(1);
      await expect(visibleView).toBeVisible();
      await expect(page.locator("html")).toHaveAttribute("data-theme", colorScheme);
      const nav = page.getByRole("navigation", { name: "주 메뉴" });
      await expect(nav.getByRole("button", { name: "거래 추가" })).toBeVisible();
      const mainBox = await page.getByRole("main").boundingBox();
      const navBox = await nav.boundingBox();
      if (desktop) {
        expect(navBox!.width).toBe(220);
        expect(mainBox!.x).toBeGreaterThanOrEqual(navBox!.x + navBox!.width);
      } else {
        expect(navBox!.y + navBox!.height).toBe(page.viewportSize()!.height);
      }
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(page.viewportSize()!.width);
      if (view === "analytics") await expect(page.locator(".recharts-pie-sector path")).toHaveCount(3);
      if (view === "budget") {
        // 합성 fixture의 누적 지출이 평평하면 SVG 그룹의 bounding height가 0이라도 선은 그려진다.
        const chartLine = page.locator(".recharts-line path.recharts-line-curve").first();
        await expect(chartLine).toHaveAttribute("d", /M.*[LC]/);
        expect(await chartLine.evaluate(el => (el as SVGPathElement).getBBox().width)).toBeGreaterThan(0);
        expect(await chartLine.evaluate(el => getComputedStyle(el).stroke)).not.toBe("none");
      }
      if (view === "calendar") {
        const calendar = page.getByRole("region", { name: "월별 거래 달력" });
        const list = page.getByRole("heading", { name: /^10월 1일/ });
        const calendarBox = await calendar.boundingBox();
        const listBox = await list.boundingBox();
        if (desktop) expect(listBox!.x).toBeGreaterThan(calendarBox!.x + calendarBox!.width);
        else expect(listBox!.y).toBeGreaterThan(calendarBox!.y + calendarBox!.height);
        await expect(page.getByRole("link", { name: "예산 요약, 예산 화면으로 이동" })).toBeVisible();
      }
      // 320px 검사와 실제 휴대폰 시안 크기를 모두 기록한다. 테스트 fixture 외 데이터는 없다.
      if (!desktop) await page.setViewportSize({ width: 390, height: 844 });
      await page.evaluate(() => document.fonts.ready);
      await page.mouse.move(4, 4);
      await page.screenshot({ path: testInfo.outputPath(`${view}-${colorScheme}.png`), animations: "disabled" });
      if (!desktop) await page.setViewportSize({ width: 320, height: 844 });
    }
    await page.goto(routes[0][0]);
    await page.getByRole("button", { name: "거래 추가", exact: true }).click();
    await expect(page.getByRole("heading", { name: "거래 추가" })).toBeVisible();
    if (!desktop) await page.setViewportSize({ width: 390, height: 844 });
    await page.screenshot({ path: testInfo.outputPath(`add-${colorScheme}.png`), animations: "disabled" });
    await page.getByRole("button", { name: "Close" }).click();
    await page.getByRole("button", { name: /점심 식사/ }).click();
    await expect(page.getByRole("heading", { name: "지출 수정" })).toBeVisible();
    await page.getByLabel("환급받은 금액(선택)").fill("12500");
    await expect(page.getByLabel("환급받은 날짜")).toBeVisible();
    await page.getByLabel("환급받은 날짜").scrollIntoViewIfNeeded();
    await page.screenshot({ path: testInfo.outputPath(`refund-edit-${colorScheme}.png`), animations: "disabled" });
    await page.getByRole("button", { name: "Close" }).click();
  });
}

test("한 공통 토큰을 바꿔도 달력·예산·분석의 조회 값과 주소는 그대로다", async ({ page }) => {
  test.setTimeout(180_000);
  const ready = expect.configure({ timeout: 15_000 });
  for (const [route, view] of routes.slice(0, 3)) {
    await page.goto(route);
    const root = page.locator(`[data-workspace-view="${view}"]:visible`);
    await ready(root).toHaveCount(1);
    const target = view === "budget" ? root.locator('[data-slot="progress-indicator"]').first() : root.locator(".bg-workspace-accent").first();
    await ready(target).toBeVisible();
    const background = () => target.evaluate(el => getComputedStyle(el).backgroundColor);
    // 진행 막대에는 CSS 전환이 있으므로, 전환 없는 참조 색의 계산 값을 얻은 뒤
    // 실제 요소가 그 값에 도달할 때까지 기다린다. 중간 색이나 브라우저별 색 표기에는 의존하지 않는다.
    const accent = () => page.evaluate(() => {
      const probe = document.createElement("span");
      probe.style.cssText = "position:fixed;visibility:hidden;background-color:var(--ab-accent);transition:none";
      document.body.append(probe);
      try {
        return getComputedStyle(probe).backgroundColor;
      } finally {
        probe.remove();
      }
    });
    // 지연 로드 차트의 축/범례를 포함한 같은 화면을 비교한다. 준비 전 텍스트는 기준이 될 수 없다.
    // 글꼴 로딩에 따른 축 너비 변화가 끝난 뒤 실제 합성 fixture의 값과 차트가 그려졌는지 확인한다.
    await page.evaluate(() => document.fonts.ready);
    if (view === "budget") {
      const chart = root.locator(".recharts-wrapper");
      const xTicks = chart.locator(".recharts-xAxis-tick-labels .recharts-cartesian-axis-tick-value");
      const yTicks = chart.locator(".recharts-yAxis-tick-labels .recharts-cartesian-axis-tick-value");
      await ready(chart.locator(".recharts-line path.recharts-line-curve").first()).toHaveAttribute("d", /M.*[LC]/, { timeout: 15_000 });
      await ready(xTicks.first()).toHaveText("1");
      await ready(xTicks.last()).toHaveText("31");
      await ready(yTicks.first()).toHaveText("0만");
      await ready(yTicks.last()).toHaveText("300만");
      await ready(root.getByRole("region", { name: "이번 달 예산" })).toContainText("₩2,983,800");
      await ready(root).toContainText("오늘까지 ₩16,200 (1%)");
    } else if (view === "analytics") {
      await ready(root.locator(".recharts-pie-sector path")).toHaveCount(3, { timeout: 15_000 });
      await ready(root.getByRole("region", { name: "이번 달 현황" })).toContainText("₩2,983,800");
      await ready(root).toContainText("₩3,000,000");
      await ready(root).toContainText("₩16,200");
    } else {
      await ready(root.getByRole("heading", { name: /^10월 1일/ })).toBeVisible();
      await ready(root).toContainText("₩16,200");
      await ready(root).toContainText("+₩3,000,000");
    }
    const current = await accent();
    await ready.poll(background).toBe(current);
    const content = await root.innerText();
    const url = page.url();
    try {
      await page.evaluate(() => document.documentElement.style.setProperty("--ab-accent", "oklch(0.44 0.12 257)"));
      const changed = await accent();
      expect(changed).not.toBe(current);
      await ready.poll(background).toBe(changed);
      expect(await root.innerText()).toEqual(content);
      expect(page.url()).toEqual(url);
    } finally {
      await page.evaluate(() => document.documentElement.style.removeProperty("--ab-accent"));
    }
    await ready.poll(background).toBe(current);
    expect(await root.innerText()).toEqual(content);
    expect(page.url()).toEqual(url);
  }
});
