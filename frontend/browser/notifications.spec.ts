import type { BrowserContext, Page } from "@playwright/test";
import { expect, test } from "./fixtures";
import { BACKEND_BASE_URL, SECOND_FAMILY_UUID, WEB_BASE_URL } from "./settings";

test("알림 목록을 표시한다", async ({ page }) => {
  await page.goto("/notifications");

  await expect(page.getByText("식비 예산이 80%를 넘었습니다")).toBeVisible();
  await expect(page.getByText("교통비 예산 사용 현황")).toBeVisible();
});

test("세션이 없으면 알림 화면을 열 수 없다", async ({ browser }) => {
  const context = await browser.newContext();

  try {
    const page = await context.newPage();

    await page.goto("/notifications");
    await expect(page).toHaveURL(/\/(?:$|auth\/signin)/);
  } finally {
    await context.close();
  }
});

test("알림이 많아도 알림 창 목록이 카드 안에서 스크롤된다", async ({ page, request }) => {
  const response = await request.post(`${BACKEND_BASE_URL}/__test/notifications-count`, {
    data: { extra: 12 },
  });
  expect(response.ok()).toBeTruthy();

  await page.goto("/calendar");
  await page.getByRole("button", { name: /^알림/ }).click();

  const popover = page.locator('[data-slot="popover-content"]');
  await expect(popover.getByText("추가 알림 1", { exact: true })).toBeVisible();

  const { popoverBottom, lastItemBottom, viewportHeight } = await popover.evaluate((element) => {
    const items = element.querySelectorAll('[data-slot="notification-list"] > *');
    const last = items[items.length - 1];
    return {
      popoverBottom: element.getBoundingClientRect().bottom,
      lastItemBottom: last.getBoundingClientRect().bottom,
      viewportHeight: window.innerHeight,
    };
  });

  // 카드는 화면 안에 들어오고, 목록은 카드 아래로 넘쳐 그려지지 않고 잘린 채 스크롤된다.
  expect(popoverBottom).toBeLessThanOrEqual(viewportHeight);
  await expect(page.getByRole("link", { name: "전체 보기 →" })).toBeInViewport();
  expect(lastItemBottom).toBeGreaterThan(popoverBottom);
  const lastItemVisible = await popover.evaluate((element) => {
    const items = element.querySelectorAll('[data-slot="notification-list"] > *');
    const last = items[items.length - 1].getBoundingClientRect();
    const hit = document.elementFromPoint(last.left + 10, Math.min(last.top + 10, window.innerHeight - 1));
    return element.contains(hit);
  });
  expect(lastItemVisible).toBe(false);

  // 「전체 보기」 위에 목록이 겹쳐 그려지지 않는다.
  const footerOnTop = await page.getByRole("link", { name: "전체 보기 →" }).evaluate((link) => {
    const box = link.getBoundingClientRect();
    const hit = document.elementFromPoint(box.left + box.width / 2, box.top + box.height / 2);
    return link === hit || link.contains(hit);
  });
  expect(footerOnTop).toBe(true);
});

const UNREAD_TITLE = "식비 예산이 80%를 넘었습니다";
const READ_TITLE = "교통비 예산 사용 현황";
const FAMILY_CHANGED_NOTICE = /다른 곳에서 가족을 바꿔 알림을 열지 않았습니다/;

/** 다른 탭이 가족을 바꾼 것처럼 고른 가족의 쿠키만 바꾼다. 이 탭의 화면은 이전 가족으로 남는다 */
async function switchFamilyElsewhere(context: BrowserContext) {
  await context.addCookies([
    { name: "selected_family_uuid", value: SECOND_FAMILY_UUID, url: WEB_BASE_URL, httpOnly: true, sameSite: "Lax" },
  ]);
}

async function expectSecondFamilyScreen(page: Page) {
  if (page.viewportSize()!.width < 768) return;
  await expect(page.getByRole("combobox", { name: "가족 선택" })).toHaveText("두 번째 가족");
}

for (const [name, title] of [["읽지 않은", UNREAD_TITLE], ["이미 읽은", READ_TITLE]]) {
  // 읽음 처리 경로는 가짜 백엔드에 없어, 읽음으로 바꾸려 하면 fixture 가 테스트를 실패시킨다
  test(`알림 화면에서 이전 가족의 ${name} 알림을 누르면 이동하지 않고 알린다`, async ({ page, context, request }) => {
    await request.post(`${BACKEND_BASE_URL}/__test/second-family`);
    await page.goto("/notifications");
    await expect(page.getByText(title)).toBeVisible();

    await switchFamilyElsewhere(context);
    await page.getByRole("button", { name: title }).click();

    await expect(page.getByText(FAMILY_CHANGED_NOTICE)).toBeVisible();
    await expect(page).toHaveURL(/\/notifications$/);
    await expectSecondFamilyScreen(page);
  });

  test(`헤더의 알림 종에서 이전 가족의 ${name} 알림을 누르면 창을 닫고 이동하지 않은 채 알린다`, async ({ page, context, request }) => {
    await request.post(`${BACKEND_BASE_URL}/__test/second-family`);
    await page.goto("/categories");
    await page.getByRole("button", { name: /^알림/ }).click();
    const popover = page.locator('[data-slot="popover-content"]');
    await expect(popover.getByText(title)).toBeVisible();

    await switchFamilyElsewhere(context);
    await popover.getByRole("button", { name: title }).click();

    await expect(page.getByText(FAMILY_CHANGED_NOTICE)).toBeVisible();
    await expect(popover).toHaveCount(0);
    await expect(page).toHaveURL(/\/categories$/);
    await expectSecondFamilyScreen(page);
  });
}

test("같은 가족의 이미 읽은 알림을 누르면 예산 화면으로 이동한다", async ({ page }) => {
  await page.goto("/notifications");
  await page.getByRole("button", { name: READ_TITLE }).click();

  await expect(page).toHaveURL(/\/budget$/);
});
