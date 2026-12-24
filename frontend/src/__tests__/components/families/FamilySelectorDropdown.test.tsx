jest.mock("@/actions/family/get-families-action", () => ({
  getFamiliesAction: jest.fn(),
}));
jest.mock("@/actions/family/get-selected-family-action", () => ({
  getSelectedFamilyAction: jest.fn(),
}));
jest.mock("@/actions/family/select-family-action", () => ({
  selectFamilyAction: jest.fn(),
}));

const mockRefreshSession = jest.fn().mockResolvedValue(true);
jest.mock("@/lib/client/use-session-refresh", () => ({
  useSessionRefresh: () => ({ refreshSession: mockRefreshSession }),
}));
jest.mock("@/lib/client/navigation", () => ({ useAppRouter: jest.fn() }));
jest.mock("sonner", () => ({ toast: { error: jest.fn() } }));

import { getFamiliesAction } from "@/actions/family/get-families-action";
import { getSelectedFamilyAction } from "@/actions/family/get-selected-family-action";
import { selectFamilyAction } from "@/actions/family/select-family-action";
import { useScreenFamily } from "@/components/families/screen-family";
import { FamilySelectorDropdown } from "@/components/families/FamilySelectorDropdown";
import { useAppRouter } from "@/lib/client/navigation";
import { act, render, renderHook, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { toast } from "sonner";

const families = [
  {
    uuid: "family-1",
    name: "우리 가족",
    monthlyBudget: 0,
    createdAt: "2026-01-01T00:00:00.000Z",
    updatedAt: "2026-01-01T00:00:00.000Z",
    memberCount: 2,
    expenseCount: 0,
    categoryCount: 0,
  },
  {
    uuid: "family-2",
    name: "다른 가족",
    monthlyBudget: 0,
    createdAt: "2026-01-01T00:00:00.000Z",
    updatedAt: "2026-01-01T00:00:00.000Z",
    memberCount: 1,
    expenseCount: 0,
    categoryCount: 0,
  },
];

describe("FamilySelectorDropdown", () => {
  beforeAll(() => {
    Object.defineProperty(HTMLElement.prototype, "hasPointerCapture", {
      configurable: true,
      value: () => false,
    });
    Object.defineProperty(HTMLElement.prototype, "scrollIntoView", {
      configurable: true,
      value: () => undefined,
    });
  });

  beforeEach(() => {
    jest.clearAllMocks();
    window.history.replaceState(null, "", "/");
    mockRefreshSession.mockResolvedValue(true);
    jest.mocked(getFamiliesAction).mockResolvedValue({
      success: true,
      data: families,
    });
    jest.mocked(getSelectedFamilyAction).mockResolvedValue({
      success: true,
      data: families[0].uuid,
    });
  });

  it("가족 전환 action부터 refresh 완료까지 Select를 비활성화하고 진행 표시를 유지한다", async () => {
    const router = createRouter();
    jest.mocked(useAppRouter).mockReturnValue(router);

    let resolveAction!: (result: Awaited<ReturnType<typeof selectFamilyAction>>) => void;
    jest.mocked(selectFamilyAction).mockReturnValue(
      new Promise((resolve) => {
        resolveAction = resolve;
      }),
    );

    const view = render(<FamilySelectorDropdown selectedFamilyUuid="family-1" />);
    const user = userEvent.setup();

    await selectFamily(user, "다른 가족");

    expect(screen.getByRole("combobox", { name: "가족 전환 중" })).toBeDisabled();
    expect(screen.getByText("전환 중...")).toBeInTheDocument();

    router.isPending = true;
    view.rerender(<FamilySelectorDropdown selectedFamilyUuid="family-1" />);

    await act(async () => {
      resolveAction({ success: true, data: undefined });
    });

    expect(selectFamilyAction).toHaveBeenCalledTimes(1);
    expect(selectFamilyAction).toHaveBeenCalledWith("family-2");
    expect(mockRefreshSession).toHaveBeenCalledTimes(1);
    expect(router.refresh).toHaveBeenCalledTimes(1);
    expect(screen.getByRole("combobox", { name: "가족 전환 중" })).toBeDisabled();

    router.isPending = false;
    view.rerender(<FamilySelectorDropdown selectedFamilyUuid="family-1" />);

    expect(screen.getByRole("combobox", { name: "가족 선택" })).toBeEnabled();
    expect(screen.getByRole("combobox", { name: "가족 선택" })).toHaveTextContent(
      "다른 가족",
    );
  });

  it("설정에서 기본 가족을 바꾸면 헤더도 바꾼 가족을 보인다", async () => {
    jest.mocked(useAppRouter).mockReturnValue(createRouter());
    const view = render(<FamilySelectorDropdown selectedFamilyUuid="family-1" />);
    expect(await screen.findByRole("combobox", { name: "가족 선택" })).toHaveTextContent("우리 가족");

    jest.mocked(getSelectedFamilyAction).mockResolvedValue({ success: true, data: "family-2" });
    view.rerender(<FamilySelectorDropdown selectedFamilyUuid="family-2" />);

    await waitFor(() => {
      expect(screen.getByRole("combobox", { name: "가족 선택" })).toHaveTextContent("다른 가족");
    });
    expect(selectFamilyAction).not.toHaveBeenCalled();
  });

  it.each([
    ["카테고리", "categoryId=old-category"],
    ["결제수단", "paymentMethodId=old-card"],
    ["카테고리와 결제수단", "categoryId=old-category&paymentMethodId=old-card"],
  ])("이전 가족의 %s로 거른 내역을 보다가 전환하면 그 필터를 지운다", async (_, filters) => {
    window.history.replaceState(null, "", `/transactions?tab=expenses&${filters}`);
    const router = createRouter();
    jest.mocked(useAppRouter).mockReturnValue(router);
    jest.mocked(selectFamilyAction).mockResolvedValue({ success: true, data: undefined });

    render(<FamilySelectorDropdown selectedFamilyUuid="family-1" />);
    await selectFamily(userEvent.setup(), "다른 가족");

    await waitFor(() => {
      expect(router.replace).toHaveBeenCalledWith("/transactions?tab=expenses");
    });
    expect(router.refresh).toHaveBeenCalledTimes(1);
  });

  it.each([
    ["카테고리", "categoryId=old-category"],
    ["결제수단", "paymentMethodId=old-card"],
  ])("화면을 그린 가족을 알리고, 다른 탭이 바꾼 가족의 화면을 받으면 이전 가족의 %s 필터를 지운다", async (_, filter) => {
    window.history.replaceState(null, "", `/transactions?tab=expenses&${filter}`);
    const router = createRouter();
    jest.mocked(useAppRouter).mockReturnValue(router);
    const { result: screenFamily } = renderHook(() => useScreenFamily());

    const view = render(<FamilySelectorDropdown selectedFamilyUuid="family-1" />);
    await screen.findByRole("combobox", { name: "가족 선택" });
    expect(screenFamily.current).toBe("family-1");
    expect(router.replace).not.toHaveBeenCalled();

    // 저장을 거절한 응답은 이 탭이 전환하지 않아도 헤더의 가족을 바꾼다
    jest.mocked(getSelectedFamilyAction).mockResolvedValue({ success: true, data: "family-2" });
    view.rerender(<FamilySelectorDropdown selectedFamilyUuid="family-2" />);
    expect(await screen.findByText("다른 가족")).toBeInTheDocument();

    expect(screenFamily.current).toBe("family-2");
    expect(router.replace).toHaveBeenCalledWith("/transactions?tab=expenses");
    expect(router.refresh).toHaveBeenCalledTimes(1);
  });

  it("가족을 바꾼 뒤 세션 갱신이 실패해도 저장될 가족인 새 가족을 보인다", async () => {
    const router = createRouter();
    jest.mocked(useAppRouter).mockReturnValue(router);
    jest.mocked(selectFamilyAction).mockResolvedValue({ success: true, data: undefined });
    mockRefreshSession.mockResolvedValue(false);

    render(<FamilySelectorDropdown selectedFamilyUuid="family-1" />);
    await selectFamily(userEvent.setup(), "다른 가족");

    await waitFor(() => {
      expect(router.refresh).toHaveBeenCalledTimes(1);
    });
    expect(screen.getByRole("combobox", { name: "가족 선택" })).toHaveTextContent("다른 가족");
    expect(toast.error).not.toHaveBeenCalled();
  });

  describe("다른 탭", () => {
    const channel = { postMessage: jest.fn(), close: jest.fn(), onmessage: null as ((event: { data: string }) => void) | null };

    beforeEach(() => {
      Object.assign(globalThis, { BroadcastChannel: jest.fn(() => channel) });
    });

    afterEach(() => {
      Reflect.deleteProperty(globalThis, "BroadcastChannel");
    });

    it("보고 있는 가족을 알리고, 다른 탭이 다른 가족을 알리면 화면을 새로 받는다", async () => {
      const router = createRouter();
      jest.mocked(useAppRouter).mockReturnValue(router);
      render(<FamilySelectorDropdown selectedFamilyUuid="family-1" />);
      await screen.findByRole("combobox", { name: "가족 선택" });
      expect(channel.postMessage).toHaveBeenCalledWith("family-1");

      channel.onmessage?.({ data: "family-1" });
      expect(router.refresh).not.toHaveBeenCalled();

      channel.onmessage?.({ data: "family-2" });
      expect(router.refresh).toHaveBeenCalledTimes(1);
    });

    it("이전 가족의 카테고리로 거른 내역을 보고 있으면 카테고리 필터를 지운다", async () => {
      window.history.replaceState(null, "", "/transactions?tab=expenses&categoryId=old-category");
      const router = createRouter();
      jest.mocked(useAppRouter).mockReturnValue(router);
      render(<FamilySelectorDropdown selectedFamilyUuid="family-1" />);
      await screen.findByRole("combobox", { name: "가족 선택" });

      channel.onmessage?.({ data: "family-2" });

      expect(router.replace).toHaveBeenCalledWith("/transactions?tab=expenses");
      expect(router.refresh).toHaveBeenCalledTimes(1);
    });
  });

  it("전환 action이 실패하면 이전 선택을 복구하고 오류를 표시한다", async () => {
    jest.mocked(useAppRouter).mockReturnValue(createRouter());
    jest.mocked(selectFamilyAction).mockResolvedValue({
      success: false,
      error: { code: "F001", message: "전환 실패" },
    });

    render(<FamilySelectorDropdown selectedFamilyUuid="family-1" />);
    const user = userEvent.setup();

    await selectFamily(user, "다른 가족");

    await waitFor(() => {
      expect(screen.getByRole("combobox", { name: "가족 선택" })).toBeEnabled();
    });
    expect(screen.getByRole("combobox", { name: "가족 선택" })).toHaveTextContent(
      "우리 가족",
    );
    expect(selectFamilyAction).toHaveBeenCalledWith("family-2");
    expect(mockRefreshSession).not.toHaveBeenCalled();
    expect(toast.error).toHaveBeenCalledWith("가족 전환에 실패했습니다.");
  });

  it("전환 action이 예외를 던지면 이전 선택을 복구하고 오류를 알린 뒤 화면을 서버의 선택에 맞춘다", async () => {
    const router = createRouter();
    jest.mocked(useAppRouter).mockReturnValue(router);
    jest.mocked(selectFamilyAction).mockRejectedValue(new Error("network"));

    render(<FamilySelectorDropdown selectedFamilyUuid="family-1" />);
    const user = userEvent.setup();

    await selectFamily(user, "다른 가족");

    await waitFor(() => {
      expect(screen.getByRole("combobox", { name: "가족 선택" })).toBeEnabled();
    });
    expect(screen.getByRole("combobox", { name: "가족 선택" })).toHaveTextContent(
      "우리 가족",
    );
    expect(selectFamilyAction).toHaveBeenCalledWith("family-2");
    expect(mockRefreshSession).not.toHaveBeenCalled();
    expect(toast.error).toHaveBeenCalledWith("가족 전환에 실패했습니다.");
    expect(router.refresh).toHaveBeenCalledTimes(1);
  });
});

async function selectFamily(
  user: ReturnType<typeof userEvent.setup>,
  familyName: string,
) {
  await user.click(await screen.findByRole("combobox", { name: "가족 선택" }));
  await user.click(await screen.findByRole("option", { name: familyName }));
}

function createRouter(): ReturnType<typeof useAppRouter> {
  return {
    push: jest.fn(),
    replace: jest.fn(),
    refresh: jest.fn(),
    back: jest.fn(),
    forward: jest.fn(),
    prefetch: jest.fn(),
    bfcacheId: "",
    isPending: false,
  };
}
