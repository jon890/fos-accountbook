import { expect, type Page } from "@playwright/test";
import { test } from "../browser/fixtures";
import {
  enterAmount,
  FAMILY_CHANGED_NOTICE,
  getWrites,
  isMobile,
  resetFamilyBackend,
  SECOND_FAMILY_NAME,
  switchInOtherTab,
} from "./helpers";
import { SECOND_FAMILY_UUID } from "../browser/settings";
import { FAMILY_INVITATION_TOKEN, SECOND_FAMILY_INVITATION_TOKEN } from "./settings";

interface Scenario {
  name: string;
  path: string;
  /** 첫 가족의 화면이 다 그려졌는지 보는 이름 */
  firstFamilyShows: RegExp;
  submit: (page: Page) => Promise<void>;
  /** 거절한 뒤 두 번째 가족의 화면이 됐는지 보는 이름 */
  secondFamilyShows: RegExp;
}

const scenarios: Scenario[] = [
  {
    name: "지출 등록",
    path: "/transactions",
    firstFamilyShows: /점심 식사/,
    submit: addExpense,
    secondFamilyShows: /두 번째 가족 점심/,
  },
  {
    name: "달력의 지출 등록",
    path: "/calendar?month=2026-10&date=2026-10-01",
    firstFamilyShows: /점심 식사/,
    submit: addExpense,
    secondFamilyShows: /두 번째 가족 점심/,
  },
  {
    name: "지출 수정",
    path: "/transactions",
    firstFamilyShows: /점심 식사/,
    submit: async (page) => {
      await page.getByRole("button", { name: /점심 식사/ }).click();
      await page.getByRole("button", { name: "지출 수정" }).click();
    },
    secondFamilyShows: /두 번째 가족 점심/,
  },
  {
    name: "수입 등록",
    path: "/transactions?tab=incomes",
    firstFamilyShows: /10월 월급/,
    submit: async (page) => {
      await page.getByRole("button", { name: "거래 추가" }).click();
      await page.getByRole("radio", { name: "수입", exact: true }).click();
      await enterAmount(page);
      await page.getByRole("radio", { name: "급여" }).click();
      await page.getByRole("button", { name: "수입 추가" }).click();
    },
    secondFamilyShows: /두 번째 가족 월급/,
  },
  {
    name: "수입 수정",
    path: "/transactions?tab=incomes",
    firstFamilyShows: /10월 월급/,
    submit: async (page) => {
      await page.getByRole("button", { name: /10월 월급/ }).click();
      await page.getByRole("button", { name: "수입 수정" }).click();
    },
    secondFamilyShows: /두 번째 가족 월급/,
  },
  {
    name: "고정 지출 등록",
    path: "/transactions?tab=recurring",
    firstFamilyShows: /월세/,
    submit: async (page) => {
      await page.getByRole("button", { name: "거래 추가" }).click();
      await page.getByRole("radio", { name: "정기 등록", exact: true }).click();
      await enterAmount(page);
      await page.getByRole("radio", { name: "식비" }).click();
      await page.getByLabel(/^이름/).fill("구독료");
      await page.getByLabel(/매월 결제일/).fill("25");
      await page.getByRole("button", { name: "정기 지출 추가" }).click();
    },
    secondFamilyShows: /두 번째 가족 월세/,
  },
  {
    name: "고정 지출 수정",
    path: "/transactions?tab=recurring",
    firstFamilyShows: /월세/,
    submit: async (page) => {
      await page.getByRole("button", { name: /월세/ }).click();
      await page.getByRole("button", { name: "고정지출 수정" }).click();
    },
    secondFamilyShows: /두 번째 가족 월세/,
  },
  {
    name: "고정 수입 등록",
    path: "/transactions?tab=recurring",
    firstFamilyShows: /월세/,
    submit: async (page) => {
      await page.getByRole("button", { name: "거래 추가" }).click();
      await page.getByRole("radio", { name: "정기 등록", exact: true }).click();
      await page
        .getByRole("radiogroup", { name: "정기 등록 종류" })
        .getByRole("radio", { name: "수입", exact: true })
        .click();
      await enterAmount(page);
      await page.getByRole("radio", { name: "급여" }).click();
      await page.getByLabel(/^이름/).fill("월급");
      await page.getByLabel(/매월 기록일/).fill("25");
      await page.getByRole("button", { name: "정기 수입 추가" }).click();
    },
    secondFamilyShows: /두 번째 가족 월세/,
  },
  {
    name: "고정 수입 수정",
    path: "/transactions?tab=recurring&kind=income",
    firstFamilyShows: /정기 급여/,
    submit: async (page) => {
      await page.getByRole("button", { name: /정기 급여/ }).click();
      await page.getByLabel(/^이름/).fill("보너스");
      await page.getByRole("button", { name: "정기 수입 수정" }).click();
    },
    secondFamilyShows: /두 번째 가족 급여/,
  },
  {
    name: "할부 등록",
    path: "/transactions?tab=installments",
    firstFamilyShows: /노트북/,
    submit: async (page) => {
      await page.getByRole("button", { name: "할부 추가" }).click();
      await page.getByLabel("이름").fill("냉장고");
      await page.getByLabel("총 금액 (원)").fill("1200000");
      await page.getByLabel("할부 개월").fill("12");
      await page.getByRole("button", { name: "저장" }).click();
    },
    secondFamilyShows: /두 번째 가족 노트북/,
  },
  {
    name: "할부 수정",
    path: "/transactions?tab=installments",
    firstFamilyShows: /노트북/,
    submit: async (page) => {
      await page.getByRole("button", { name: /노트북/ }).click();
      await page.getByRole("button", { name: "저장" }).click();
    },
    secondFamilyShows: /두 번째 가족 노트북/,
  },
  {
    name: "예산 항목 등록",
    path: "/budget",
    firstFamilyShows: /^용돈 수정/,
    submit: async (page) => {
      await page.getByRole("button", { name: "항목 추가" }).click();
      await page.getByLabel("이름").fill("여행");
      await page.getByRole("dialog").getByRole("button", { name: /생활/ }).click();
      await page.getByRole("button", { name: "저장" }).click();
    },
    secondFamilyShows: /^두 번째 가족 용돈 수정/,
  },
  {
    name: "예산 항목 수정",
    path: "/budget",
    firstFamilyShows: /^용돈 수정/,
    submit: async (page) => {
      await page.getByRole("button", { name: "용돈 수정" }).click();
      await page.getByRole("button", { name: "저장" }).click();
    },
    secondFamilyShows: /^두 번째 가족 용돈 수정/,
  },
];

test.beforeEach(async ({ page, request }) => {
  await resetFamilyBackend(request);
  // 탭끼리 알리는 채널을 없애, 다른 탭이 가족을 바꿨지만 이 탭의 화면은 아직 이전 가족인 때를 만든다
  await page.addInitScript(() => Reflect.deleteProperty(window, "BroadcastChannel"));
});

for (const scenario of scenarios) {
  test(`화면이 이전 가족일 때 ${scenario.name}은 어느 가족에도 저장하지 않고 알린다`, async ({ page, context, request }) => {
    await page.goto(scenario.path);
    await expect(page.getByRole("button", { name: scenario.firstFamilyShows })).toBeVisible();

    await switchInOtherTab(context);
    await scenario.submit(page);

    await expect(page.getByText(FAMILY_CHANGED_NOTICE)).toBeVisible();
    await expect(page.getByRole("dialog")).toHaveCount(0);
    await expect(page.getByRole("button", { name: scenario.secondFamilyShows })).toBeVisible();
    if (!isMobile(page)) {
      await expect(page.getByRole("combobox", { name: "가족 선택" })).toHaveText(SECOND_FAMILY_NAME);
    }
    expect(await getWrites(request)).toEqual([]);
  });
}

test("화면이 이전 가족일 때 카테고리 등록은 어느 가족에도 저장하지 않고 알린다", async ({ page, context, request }) => {
  await page.goto("/categories");
  await page.getByRole("button", { name: "카테고리 추가" }).click();
  await page.getByLabel("카테고리 이름 *").fill("간식");

  await switchInOtherTab(context);
  await page.getByRole("button", { name: "추가", exact: true }).click();

  await expect(page.getByText(FAMILY_CHANGED_NOTICE)).toBeVisible();
  await expect(page.getByRole("main").getByText(SECOND_FAMILY_NAME)).toBeVisible();
  expect(await getWrites(request)).toEqual([]);
});

test("화면이 이전 가족일 때 카테고리 수정은 어느 가족에도 저장하지 않고 알린다", async ({ page, context, request }) => {
  await page.goto("/categories");
  await page.getByRole("button", { name: "식비 수정" }).click();
  await page.getByLabel("카테고리 이름 *").fill("간식");

  await switchInOtherTab(context);
  await page.getByRole("button", { name: "수정", exact: true }).click();

  await expect(page.getByText(FAMILY_CHANGED_NOTICE)).toBeVisible();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  await expect(page.getByRole("main").getByText(SECOND_FAMILY_NAME)).toBeVisible();
  expect(await getWrites(request)).toEqual([]);
});

test("화면이 이전 가족일 때 거래 창의 결제수단 추가는 어느 가족에도 저장하지 않고 알린다", async ({ page, context, request }) => {
  await page.goto("/transactions");
  await page.getByRole("button", { name: "거래 추가" }).click();
  await page.getByRole("combobox", { name: "결제수단(선택)" }).click();
  await page.getByRole("option", { name: "새 결제수단" }).click();
  await page.getByLabel("새 결제수단 이름").fill("생활비 카드");

  await switchInOtherTab(context);
  await page.getByRole("button", { name: "결제수단 추가" }).click();

  await expect(page.getByText(FAMILY_CHANGED_NOTICE)).toBeVisible();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  await expect(page.getByRole("button", { name: /두 번째 가족 점심/ })).toBeVisible();
  expect(await getWrites(request)).toEqual([]);
});

test("화면이 이전 가족일 때 결제수단 화면의 추가는 어느 가족에도 저장하지 않고 알린다", async ({ page, context, request }) => {
  await page.goto("/payment-methods");
  await page.getByRole("button", { name: "결제수단 추가" }).click();
  await page.getByRole("textbox", { name: "이름" }).fill("생활비 카드");

  await switchInOtherTab(context);
  await page.getByRole("button", { name: "저장" }).click();

  await expect(page.getByText(FAMILY_CHANGED_NOTICE)).toBeVisible();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  expect(await getWrites(request)).toEqual([]);
});

test("화면이 이전 가족일 때 초대 링크는 만들지 않고 알리며, 다시 열면 지금 가족의 링크를 만든다", async ({ page, context, request }) => {
  await page.goto("/menu");
  await page.getByRole("button", { name: "구성원 초대" }).click();
  await expect(page.getByText(FAMILY_INVITATION_TOKEN)).toBeVisible();

  await switchInOtherTab(context);
  await page.getByRole("button", { name: "새 초대 링크 생성" }).click();

  await expect(page.getByText(FAMILY_CHANGED_NOTICE)).toBeVisible();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  await expect(page.getByRole("main").getByText(SECOND_FAMILY_NAME)).toBeVisible();
  expect(await getWrites(request)).toEqual([]);

  await page.getByRole("button", { name: "구성원 초대" }).click();
  await expect(page.getByText(SECOND_FAMILY_INVITATION_TOKEN)).toBeVisible();
  await page.getByRole("button", { name: "새 초대 링크 생성" }).click();
  await expect(page.getByText("초대 링크가 생성되었습니다")).toBeVisible();
  expect(await getWrites(request)).toEqual([
    { method: "POST", familyUuid: SECOND_FAMILY_UUID, resource: "invitations" },
  ]);
});

test("화면이 이전 가족일 때 초대 창을 열면 다른 가족의 초대 링크를 보이지 않고 알린다", async ({ page, context }) => {
  await page.goto("/menu");
  await expect(page.getByRole("button", { name: "구성원 초대" })).toBeVisible();

  await switchInOtherTab(context);
  await page.getByRole("button", { name: "구성원 초대" }).click();

  await expect(page.getByText(FAMILY_CHANGED_NOTICE)).toBeVisible();
  await expect(page.getByRole("dialog")).toHaveCount(0);
  await expect(page.getByRole("main").getByText(SECOND_FAMILY_NAME)).toBeVisible();
});

test("저장을 거절한 뒤 이전 가족의 카테고리 필터를 지우고, 다시 입력하면 지금 가족에 저장한다", async ({ page, context, request }) => {
  await page.goto("/transactions?categoryId=33333333-3333-4333-8333-333333333333");
  await expect(page.getByRole("button", { name: /점심 식사/ })).toBeVisible();

  await switchInOtherTab(context);
  await addExpense(page);
  await expect(page.getByText(FAMILY_CHANGED_NOTICE)).toBeVisible();
  await expect(page).toHaveURL(/\/transactions$/);
  await expect(page.getByRole("button", { name: /두 번째 가족 점심/ })).toBeVisible();

  await addExpense(page);
  await expect(page.getByText("지출이 성공적으로 추가되었습니다.")).toBeVisible();
  expect(await getWrites(request)).toHaveLength(1);
});

async function addExpense(page: Page) {
  await page.getByRole("button", { name: "거래 추가" }).click();
  await enterAmount(page);
  await page.getByRole("radio", { name: "식비" }).click();
  await page.getByRole("button", { name: "지출 추가" }).click();
}
