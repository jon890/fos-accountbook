jest.mock("@/actions/family/refresh-family-views-action", () => ({
  refreshFamilyViewsAction: jest.fn().mockResolvedValue({ success: true, data: undefined }),
}));
jest.mock("@/actions/family/get-families-action", () => ({
  getFamiliesAction: jest.fn(),
}));
jest.mock("@/actions/user/get-user-profile-action", () => ({
  getUserProfileAction: jest.fn(),
}));
jest.mock("@/actions/user/set-default-family-action", () => ({
  setDefaultFamilyAction: jest.fn(),
}));

const mockRefreshSession = jest.fn().mockResolvedValue(true);
jest.mock("@/lib/client/use-session-refresh", () => ({
  useSessionRefresh: () => ({ refreshSession: mockRefreshSession }),
}));
jest.mock("@/lib/client/navigation", () => ({ useAppRouter: jest.fn() }));
jest.mock("@/lib/client/load-document", () => ({ loadDocument: jest.fn() }));
jest.mock("sonner", () => ({ toast: { error: jest.fn() } }));

import { getFamiliesAction } from "@/actions/family/get-families-action";
import { setDefaultFamilyAction } from "@/actions/user/set-default-family-action";
import { getUserProfileAction } from "@/actions/user/get-user-profile-action";
import { FamilySelectorPage } from "@/components/families/FamilySelectorPage";
import { refreshFamilyViewsAction } from "@/actions/family/refresh-family-views-action";
import { loadDocument } from "@/lib/client/load-document";
import { useAppRouter } from "@/lib/client/navigation";
import { act, render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { toast } from "sonner";

const family = {
  uuid: "family-1",
  name: "우리 가족",
  monthlyBudget: 0,
  createdAt: "2026-01-01T00:00:00.000Z",
  updatedAt: "2026-01-01T00:00:00.000Z",
  memberCount: 1,
  expenseCount: 0,
  categoryCount: 0,
};

describe("FamilySelectorPage", () => {
  beforeEach(() => {
    jest.clearAllMocks();
    mockRefreshSession.mockResolvedValue(true);
    jest.mocked(getFamiliesAction).mockResolvedValue({
      success: true,
      data: [family],
    });
    jest.mocked(getUserProfileAction).mockResolvedValue({
      success: true,
      data: {
        timezone: "Asia/Seoul",
        language: "ko",
        currency: "KRW",
        defaultFamilyUuid: "",
      },
    });
  });

  it("자동 선택은 action과 session 갱신을 한 번씩 실행하고 navigation 완료까지 진행 표시를 유지한다", async () => {
    const router = createRouter();
    jest.mocked(useAppRouter).mockReturnValue(router);

    let resolveAction!: (value: { success: true; data: undefined }) => void;
    jest.mocked(setDefaultFamilyAction).mockReturnValue(
      new Promise((resolve) => {
        resolveAction = resolve;
      }),
    );

    const view = render(<FamilySelectorPage />);

    await waitFor(() => {
      expect(setDefaultFamilyAction).toHaveBeenCalledWith(family.uuid);
    });
    expect(mockRefreshSession).not.toHaveBeenCalled();
    expect(screen.getByRole("status")).toHaveTextContent("이동 중...");

    router.isPending = true;
    view.rerender(<FamilySelectorPage />);

    await act(async () => {
      resolveAction({ success: true, data: undefined });
    });

    expect(setDefaultFamilyAction).toHaveBeenCalledTimes(1);
    expect(mockRefreshSession).toHaveBeenCalledTimes(1);
    expect(router.push).toHaveBeenCalledWith("/calendar");
    expect(loadDocument).not.toHaveBeenCalled();
    expect(screen.getByRole("status")).toHaveTextContent("이동 중...");
    expect(screen.getByRole("button", { name: "이동 중..." })).toBeDisabled();
    expect(screen.getByText("우리 가족").closest("[aria-disabled]")).toHaveAttribute(
      "aria-disabled",
      "true",
    );

    router.isPending = false;
    view.rerender(<FamilySelectorPage />);

    expect(screen.queryByRole("status")).not.toBeInTheDocument();
    expect(screen.getByRole("button", { name: "새 가족 만들기" })).toBeEnabled();
    expect(screen.getByText("우리 가족").closest("[aria-disabled]")).toHaveAttribute(
      "aria-disabled",
      "false",
    );
  });

  it("가족 선택 action이 실패하면 진행 상태를 해제하고 오류를 표시한다", async () => {
    const router = createRouter();
    jest.mocked(useAppRouter).mockReturnValue(router);
    jest.mocked(setDefaultFamilyAction).mockResolvedValue({
      success: false,
      error: { code: "F001", message: "선택 실패" },
    });

    render(<FamilySelectorPage />);

    await waitFor(() => {
      expect(setDefaultFamilyAction).toHaveBeenCalledWith(family.uuid);
    });

    await waitFor(() => {
      expect(screen.queryByRole("status")).not.toBeInTheDocument();
    });
    expect(toast.error).toHaveBeenCalledWith("가족 선택에 실패했습니다.");
    expect(mockRefreshSession).not.toHaveBeenCalled();
    expect(router.push).not.toHaveBeenCalled();
  });

  it("가족 선택 action이 예외를 던지면 진행 상태를 해제하고 오류를 표시한다", async () => {
    const router = createRouter();
    jest.mocked(useAppRouter).mockReturnValue(router);
    jest.mocked(getFamiliesAction).mockResolvedValue({
      success: true,
      data: [family, { ...family, uuid: "family-2", name: "다른 가족" }],
    });
    jest.mocked(setDefaultFamilyAction).mockRejectedValue(new Error("network"));

    render(<FamilySelectorPage />);

    await userEvent.setup().click(await screen.findByText("우리 가족"));

    await waitFor(() => {
      expect(screen.queryByRole("status")).not.toBeInTheDocument();
    });
    expect(toast.error).toHaveBeenCalledWith("가족 선택에 실패했습니다.");
    expect(mockRefreshSession).not.toHaveBeenCalled();
  });

  it("가족은 골랐지만 세션에 반영되지 않으면 달력으로 보내지 않고 오류를 표시한다", async () => {
    const router = createRouter();
    jest.mocked(useAppRouter).mockReturnValue(router);
    jest.mocked(setDefaultFamilyAction).mockResolvedValue({ success: true, data: undefined });
    mockRefreshSession.mockResolvedValue(false);

    render(<FamilySelectorPage />);

    await waitFor(() => {
      expect(toast.error).toHaveBeenCalledWith("가족 선택에 실패했습니다.");
    });
    expect(router.push).not.toHaveBeenCalled();
  });

  it.each([
    ["요청이 끊기면", () => Promise.reject(new Error("network"))],
    [
      "실패 결과를 받으면",
      () =>
        Promise.resolve({
          success: false as const,
          error: { code: "C003" as const, message: "화면을 새로 불러오지 못했습니다" },
        }),
    ],
  ])(
    "가족을 고른 뒤 화면 새로 받기에서 %s 옛 화면을 쓰지 않도록 달력 문서를 새로 불러온다",
    async (_, refresh) => {
      const router = createRouter();
      jest.mocked(useAppRouter).mockReturnValue(router);
      jest.mocked(setDefaultFamilyAction).mockResolvedValue({ success: true, data: undefined });
      jest.mocked(refreshFamilyViewsAction).mockImplementationOnce(refresh);

      render(<FamilySelectorPage />);

      await waitFor(() => {
        expect(loadDocument).toHaveBeenCalledWith("/calendar");
      });
      expect(router.push).not.toHaveBeenCalled();
      expect(toast.error).not.toHaveBeenCalled();
    },
  );
});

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
