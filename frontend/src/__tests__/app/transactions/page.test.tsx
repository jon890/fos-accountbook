import TransactionsPage from "@/app/(authenticated)/transactions/page";
import { getSelectedFamilyAction } from "@/actions/family/get-selected-family-action";
import { getFamilyMembersAction } from "@/actions/family/get-family-members-action";
import { getFamilyCategoriesAction } from "@/actions/category/get-categories-action";
import { getPaymentMethodsAction } from "@/actions/payment-method/get-payment-methods-action";
import { getExpensesAction } from "@/actions/expense/get-expenses-action";
import { getUserProfileAction } from "@/actions/user/get-user-profile-action";
import { getCachedSession } from "@/lib/server/cache";
import { getMonthRange } from "@/lib/utils/date-timezone";
import { redirect } from "next/navigation";
import { getRecurringExpensesAction } from "@/actions/recurring-expense";
import { getRecurringIncomesAction } from "@/actions/recurring-income";
import { getInstallmentsAction } from "@/actions/installment/get-installments-action";
import type { ReactElement } from "react";

jest.mock("@/lib/server/cache", () => ({ getCachedSession: jest.fn() }));
jest.mock("@/lib/utils/date-timezone", () => ({ getMonthRange: jest.fn() }));
jest.mock("@/actions/family/get-selected-family-action", () => ({
  getSelectedFamilyAction: jest.fn(),
}));
jest.mock("@/actions/family/get-family-members-action", () => ({
  getFamilyMembersAction: jest.fn(),
}));
jest.mock("@/actions/category/get-categories-action", () => ({
  getFamilyCategoriesAction: jest.fn(),
}));
jest.mock("@/actions/payment-method/get-payment-methods-action", () => ({
  getPaymentMethodsAction: jest.fn(),
}));
jest.mock("@/actions/expense/get-expenses-action", () => ({
  getExpensesAction: jest.fn(),
}));
jest.mock("@/actions/user/get-user-profile-action", () => ({
  getUserProfileAction: jest.fn(),
}));
jest.mock("@/actions/recurring-expense", () => ({
  getRecurringExpensesAction: jest.fn(),
}));
jest.mock("@/actions/recurring-income", () => ({
  getRecurringIncomesAction: jest.fn(),
}));
jest.mock("@/components/recurring-income/RecurringIncomeList", () => ({
  RecurringIncomeList: jest.fn(() => null),
}));
jest.mock("@/app/(authenticated)/transactions/_components/RecurringKindTabs", () => ({
  RecurringKindTabs: jest.fn(() => null),
}));
jest.mock("@/actions/installment/get-installments-action", () => ({
  getInstallmentsAction: jest.fn(),
}));
jest.mock("@/components/installment/InstallmentList", () => ({
  InstallmentList: jest.fn(() => null),
}));
jest.mock("@/components/expenses/list/ExpenseList", () => ({
  ExpenseList: jest.fn(() => null),
}));
jest.mock("@/components/expenses/summary/ExpenseSummaryWrapper", () => ({
  ExpenseSummaryWrapper: jest.fn(() => null),
}));
jest.mock("@/components/incomes/list/IncomeList", () => ({
  IncomeList: jest.fn(() => null),
}));
jest.mock("@/components/recurring-expense/RecurringExpenseList", () => ({
  RecurringExpenseList: jest.fn(() => null),
}));
jest.mock("@/app/(authenticated)/transactions/_components/TransactionsPageClient", () => ({
  TransactionsPageClient: jest.fn(() => null),
}));
jest.mock("next/navigation", () => ({
  redirect: jest.fn(() => {
    throw new Error("redirect");
  }),
}));

const mockGetSession = jest.mocked(getCachedSession);
const mockGetFamily = jest.mocked(getSelectedFamilyAction);
const mockGetMembers = jest.mocked(getFamilyMembersAction);
const mockGetCategories = jest.mocked(getFamilyCategoriesAction);
const mockGetMonthRange = jest.mocked(getMonthRange);

const paymentMethod = { uuid: "99999999-9999-4999-8999-000000000001", name: "생활비 카드" };

describe("내역 페이지", () => {
  beforeEach(() => {
    jest.clearAllMocks();
    mockGetSession.mockResolvedValue({
      user: {
        userUuid: "user-1",
        profile: {
          timezone: "America/New_York",
          language: "ko",
          currency: "KRW",
          defaultFamilyUuid: "family-1",
        },
      },
      expires: "2026-10-01T00:00:00Z",
    });
    mockGetFamily.mockResolvedValue({ success: true, data: "family-1" });
    mockGetMembers.mockResolvedValue({
      success: true,
      data: [{ userUuid: "user-1", name: "민지", email: null, image: null, role: "OWNER", joinedAt: "2026-01-01" }],
    });
    mockGetCategories.mockResolvedValue({ success: true, data: [] });
    jest.mocked(getPaymentMethodsAction).mockResolvedValue({ success: true, data: [paymentMethod] });
    mockGetMonthRange.mockReturnValue({
      startDate: "2026-09-01",
      endDate: "2026-09-30",
    });
  });

  it.each(["expenses", "incomes", "recurring", "installments"] as const)(
    "%s 탭의 slot만 서버 컴포넌트를 전달한다",
    async (tab) => {
      const page = await TransactionsPage({
        searchParams: Promise.resolve({ tab }),
      });
      const slots = {
        expenses: page.props.expenseListContent,
        incomes: page.props.incomeListContent,
        recurring: page.props.recurringListContent,
        installments: page.props.installmentListContent,
      };

      expect(page.props.activeTab).toBe(tab);
      for (const [slotTab, content] of Object.entries(slots)) {
        if (slotTab === tab) {
          expect(content).not.toBeNull();
        } else {
          expect(content).toBeNull();
        }
      }
    },
  );

  it("고정지출 탭에서는 구성원을 조회하지 않는다", async () => {
    await TransactionsPage({ searchParams: Promise.resolve({ tab: "recurring" }) });

    expect(mockGetMembers).not.toHaveBeenCalled();
    expect(mockGetCategories).toHaveBeenCalledWith("family-1");
  });

  it("할부 탭에서는 구성원을 조회하지 않는다", async () => {
    await TransactionsPage({ searchParams: Promise.resolve({ tab: "installments" }) });

    expect(mockGetMembers).not.toHaveBeenCalled();
    expect(mockGetCategories).toHaveBeenCalledWith("family-1");
  });

  it("할부 탭의 첫 결제 월 기본값은 세션 시간대가 아닌 서울 기준 월이다", async () => {
    await TransactionsPage({ searchParams: Promise.resolve({ tab: "installments" }) });

    expect(mockGetMonthRange).toHaveBeenCalledWith("America/New_York");
    expect(mockGetMonthRange).toHaveBeenCalledWith("Asia/Seoul");
  });

  it("탭을 생략하면 지출 slot만 전달한다", async () => {
    const page = await TransactionsPage({ searchParams: Promise.resolve({}) });

    expect(page.props.activeTab).toBe("expenses");
    expect(page.props.expenseListContent).not.toBeNull();
    expect(page.props.incomeListContent).toBeNull();
    expect(page.props.recurringListContent).toBeNull();
    expect(page.props.installmentListContent).toBeNull();
  });

  it.each(["unknown", "", "INCOMES", ["incomes", "recurring"]])(
    "잘못된 탭 %j는 지출 탭으로 정규화한다",
    async (tab) => {
      const page = await TransactionsPage({
        searchParams: Promise.resolve({ tab }),
      });

      expect(page.props.activeTab).toBe("expenses");
      expect(page.props.expenseListContent).not.toBeNull();
      expect(page.props.incomeListContent).toBeNull();
      expect(page.props.recurringListContent).toBeNull();
      expect(page.props.installmentListContent).toBeNull();
    },
  );

  it("수입 탭은 지출과 프로필을 조회하지 않고 세션 시간대를 사용한다", async () => {
    const page = await TransactionsPage({
      searchParams: Promise.resolve({ tab: "incomes" }),
    });

    expect(page.props.expenseListContent).toBeNull();
    expect(getExpensesAction).not.toHaveBeenCalled();
    expect(getUserProfileAction).not.toHaveBeenCalled();
    expect(mockGetMonthRange).toHaveBeenCalledWith("America/New_York");
    expect(page.props.searchParams).toMatchObject({
      startDate: "2026-09-01",
      endDate: "2026-09-30",
    });
    expect(mockGetCategories).toHaveBeenCalledWith("family-1");
  });

  it.each([
    null,
    { user: { userUuid: "user-1" }, expires: "2026-10-01T00:00:00Z" },
  ])(
    "세션이나 프로필이 없으면 서울 시간대를 사용한다: %j",
    async (session) => {
      mockGetSession.mockResolvedValue(session);

      await TransactionsPage({ searchParams: Promise.resolve({}) });

      expect(mockGetMonthRange).toHaveBeenCalledWith("Asia/Seoul");
    },
  );

  it("선택한 가족이 없으면 가족 생성 화면으로 이동한다", async () => {
    mockGetFamily.mockResolvedValue({ success: true, data: null });

    await expect(
      TransactionsPage({ searchParams: Promise.resolve({}) }),
    ).rejects.toThrow("redirect");

    expect(redirect).toHaveBeenCalledWith("/families/create");
    expect(mockGetCategories).not.toHaveBeenCalled();
  });

  it.each([
    ["expenses", (page: Awaited<ReturnType<typeof TransactionsPage>>) => page.props.expenseListContent.props.children[1].props.children],
    ["incomes", (page: Awaited<ReturnType<typeof TransactionsPage>>) => page.props.incomeListContent.props.children],
  ] as const)("가족 구성원을 %s 목록에 전달한다", async (tab, getList) => {
    const page = await TransactionsPage({ searchParams: Promise.resolve({ tab }) });
    const list = getList(page);

    expect(list.props.members).toEqual([
      expect.objectContaining({ userUuid: "user-1", name: "민지" }),
    ]);
    expect(mockGetMembers).toHaveBeenCalledWith();
  });

  it.each([
    [
      "expenses",
      (page: Awaited<ReturnType<typeof TransactionsPage>>) =>
        page.props.expenseListContent.props.children[1].props.children,
    ],
    [
      "incomes",
      (page: Awaited<ReturnType<typeof TransactionsPage>>) =>
        page.props.incomeListContent.props.children,
    ],
  ] as const)(
    "%s 탭은 구성원 조회의 일반 실패를 빈 목록으로 처리한다",
    async (tab, getList) => {
      mockGetMembers.mockResolvedValue({
        success: false,
        error: { code: "C003", message: "구성원 조회 실패" },
      });

      const page = await TransactionsPage({
        searchParams: Promise.resolve({ tab }),
      });
      const list = getList(page);

      expect(list.props.members).toEqual([]);
    },
  );

  it.each(["A001", "A002"] as const)(
    "구성원 조회 인증 실패 %s는 로그인 화면으로 이동한다",
    async (code) => {
      mockGetMembers.mockResolvedValue({
        success: false,
        error: { code, message: "세션이 만료되었습니다" },
      });

      await expect(
        TransactionsPage({ searchParams: Promise.resolve({}) }),
      ).rejects.toThrow("redirect");
      expect(redirect).toHaveBeenCalledWith(
        "/auth/signin?error=auth&message=%EC%84%B8%EC%85%98%EC%9D%B4%20%EB%A7%8C%EB%A3%8C%EB%90%98%EC%97%88%EC%8A%B5%EB%8B%88%EB%8B%A4",
      );
    },
  );

  it("구성원과 카테고리 조회를 함께 시작한다", async () => {
    let resolveMembers:
      | ((value: Awaited<ReturnType<typeof getFamilyMembersAction>>) => void)
      | undefined;
    mockGetMembers.mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          resolveMembers = resolve;
        }),
    );

    const pagePromise = TransactionsPage({
      searchParams: Promise.resolve({ tab: "expenses" }),
    });

    await new Promise((resolve) => setTimeout(resolve, 0));

    expect(mockGetMembers).toHaveBeenCalledTimes(1);
    expect(mockGetCategories).toHaveBeenCalledWith("family-1");

    resolveMembers?.({
      success: true,
      data: [],
    });
    await pagePromise;
  });

  describe("결제수단 필터", () => {
    async function expenseSlot(searchParams: Record<string, string>) {
      const page = await TransactionsPage({ searchParams: Promise.resolve(searchParams) });
      const [summary, list] = page.props.expenseListContent.props.children;
      return { summary, list: list.props.children };
    }

    it("결제수단으로 거르는 동안 목록에 조건을 넘기고 카테고리별 요약을 숨긴다", async () => {
      const { summary, list } = await expenseSlot({ paymentMethodId: paymentMethod.uuid });

      expect(summary).toBe(false);
      expect(list.props.paymentMethodId).toBe(paymentMethod.uuid);
    });

    it("결제수단으로 거르지 않으면 카테고리별 요약을 보인다", async () => {
      const { summary, list } = await expenseSlot({ categoryId: "c1" });

      expect(summary).toBeTruthy();
      expect(list.props.paymentMethodId).toBeUndefined();
    });

    it("지출 탭에만 결제수단 목록을 넘기고 다른 탭에서는 조회하지 않는다", async () => {
      const expenses = await TransactionsPage({ searchParams: Promise.resolve({}) });
      expect(expenses.props.paymentMethods).toEqual([paymentMethod]);

      jest.mocked(getPaymentMethodsAction).mockClear();
      const incomes = await TransactionsPage({ searchParams: Promise.resolve({ tab: "incomes" }) });
      expect(incomes.props.paymentMethods).toBeUndefined();
      expect(getPaymentMethodsAction).not.toHaveBeenCalled();
    });

    it("결제수단을 불러오지 못해도 내역을 보인다", async () => {
      const errorSpy = jest.spyOn(console, "error").mockImplementation(() => {});
      jest.mocked(getPaymentMethodsAction).mockResolvedValue({
        success: false,
        error: { code: "C003", message: "조회 실패" },
      });

      const page = await TransactionsPage({ searchParams: Promise.resolve({}) });

      expect(page.props.paymentMethods).toEqual([]);
      expect(page.props.expenseListContent).not.toBeNull();
      errorSpy.mockRestore();
    });
  });

  describe("정기 등록 탭", () => {
    type Slot = ReactElement<{ children: ReactElement<{ children: ReactElement[] }> }>;

    /** Suspense → 감싼 div → [종류 탭, 목록 wrapper] */
    async function recurringSlot(searchParams: Record<string, string>) {
      const page = await TransactionsPage({ searchParams: Promise.resolve({ tab: "recurring", ...searchParams }) });
      const [kindTabs, list] = (page.props.recurringListContent as Slot).props.children.props.children;
      return { kindTabs, list: list as ReactElement<{ month: string }> };
    }

    async function renderWrapper(list: ReactElement<{ month: string }>) {
      const Wrapper = list.type as (props: { month: string }) => Promise<unknown>;
      return Wrapper(list.props);
    }

    it("kind=income 이면 수입 목록에 조회 월을 넘기고 구성원을 조회하지 않는다", async () => {
      jest.mocked(getRecurringIncomesAction).mockResolvedValue({ success: true, data: { items: [] } });

      const { kindTabs, list } = await recurringSlot({ kind: "income", startDate: "2026-04-01", endDate: "2026-04-30" });

      expect((kindTabs as ReactElement<{ activeKind: string }>).props.activeKind).toBe("income");
      expect(list.props.month).toBe("2026-04");
      await renderWrapper(list);
      expect(getRecurringIncomesAction).toHaveBeenCalledWith("2026-04");
      expect(getRecurringExpensesAction).not.toHaveBeenCalled();
      expect(mockGetMembers).not.toHaveBeenCalled();
    });

    it("세션이 만료됐으면 실패 화면 대신 로그인으로 보낸다", async () => {
      jest.mocked(getRecurringIncomesAction).mockResolvedValue({
        success: false,
        error: { code: "A002", message: "세션이 만료되었습니다" },
      });

      const { list } = await recurringSlot({ kind: "income" });

      await expect(renderWrapper(list)).rejects.toThrow("redirect");
      expect(redirect).toHaveBeenCalledWith(expect.stringContaining("/auth/signin"));
    });

    it("정기 지출 조회 중 세션이 만료됐으면 실패 화면 대신 로그인으로 보낸다", async () => {
      jest.mocked(getRecurringExpensesAction).mockResolvedValue({
        success: false,
        error: { code: "A002", message: "세션이 만료되었습니다" },
      });

      const { list } = await recurringSlot({ kind: "expense" });

      await expect(renderWrapper(list)).rejects.toThrow("redirect");
      expect(redirect).toHaveBeenCalledWith(expect.stringContaining("/auth/signin"));
    });

    it("할부 조회 중 세션이 만료됐으면 실패 화면 대신 로그인으로 보낸다", async () => {
      jest.mocked(getInstallmentsAction).mockResolvedValue({
        success: false,
        error: { code: "A002", message: "세션이 만료되었습니다" },
      });

      const page = await TransactionsPage({ searchParams: Promise.resolve({ tab: "installments" }) });
      const list = (page.props.installmentListContent as ReactElement<{ children: ReactElement<Record<string, unknown>> }>)
        .props.children;
      const Wrapper = list.type as (props: Record<string, unknown>) => Promise<unknown>;

      await expect(Wrapper(list.props)).rejects.toThrow("redirect");
      expect(redirect).toHaveBeenCalledWith(expect.stringContaining("/auth/signin"));
    });

    it("인증 외의 조회 실패는 정기 수입 실패 화면을 보인다", async () => {
      jest.mocked(getRecurringIncomesAction).mockResolvedValue({
        success: false,
        error: { code: "C003", message: "서버 오류" },
      });

      const { list } = await recurringSlot({ kind: "income" });

      await expect(renderWrapper(list)).resolves.toBeTruthy();
      expect(redirect).not.toHaveBeenCalled();
    });

    it.each(["income", "expense"])("%s 는 조회 월을 고르지 않았으면 서울 기준 이번 달을 조회한다", async (kind) => {
      mockGetMonthRange.mockImplementation((timezone?: string) =>
        timezone === "Asia/Seoul"
          ? { startDate: "2026-10-01", endDate: "2026-10-31" }
          : { startDate: "2026-09-01", endDate: "2026-09-30" },
      );

      const { list } = await recurringSlot({ kind });

      expect(list.props.month).toBe("2026-10");
    });

    it.each([
      ["2026-06-01", "2026-06", false],
      ["2026-10-01", "2026-10", true],
    ])("정기 지출은 고른 달 %s 을 조회하고 이번 달인지 함께 넘긴다", async (startDate, month, isCurrentMonth) => {
      mockGetMonthRange.mockReturnValue({ startDate: "2026-10-01", endDate: "2026-10-31" });

      const { list } = await recurringSlot({ kind: "expense", startDate });

      expect(list.props).toMatchObject({ month, isCurrentMonth });
    });

    it.each<Record<string, string>>([{}, { kind: "expense" }, { kind: "INCOME" }])("kind %j 는 기존 지출 목록을 연다", async (params) => {
      jest.mocked(getRecurringExpensesAction).mockResolvedValue({
        success: true,
        data: { items: [], totalMonthlyAmount: 0, pendingConfirmations: [] },
      });

      const { kindTabs, list } = await recurringSlot(params);

      expect((kindTabs as ReactElement<{ activeKind: string }>).props.activeKind).toBe("expense");
      await renderWrapper(list);
      expect(getRecurringExpensesAction).toHaveBeenCalledWith("2026-09");
      expect(getRecurringIncomesAction).not.toHaveBeenCalled();
    });
  });
});
