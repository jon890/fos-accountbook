/**
 * SettingsPageClient 컴포넌트 테스트
 * @jest-environment jsdom
 */

// Mock modules - import 전에 선언해야 함
jest.mock("@/lib/server/auth/config", () => ({
  authConfig: { providers: [], session: { strategy: "jwt" } },
}));
jest.mock("@/lib/server/auth/auth-helpers", () => ({
  requireAuth: jest.fn(),
}));
jest.mock("@/lib/server/api/client", () => ({
  serverApiClient: jest.fn(),
}));
jest.mock("@/actions/user/set-default-family-action", () => ({
  setDefaultFamilyAction: jest.fn(),
}));
jest.mock("@/actions/user/create-api-token-action", () => ({
  createApiTokenAction: jest.fn(),
}));
jest.mock("@/actions/user/revoke-api-token-action", () => ({
  revokeApiTokenAction: jest.fn(),
}));
jest.mock("@/actions/family/update-family-action", () => ({
  updateFamilyAction: jest.fn(),
}));
// useSessionRefresh 훅 모킹
const mockRefreshSession = jest.fn();
jest.mock("@/lib/client/use-session-refresh", () => ({
  useSessionRefresh: () => ({ refreshSession: mockRefreshSession }),
}));
// useMediaQuery 훅 모킹 (BudgetEditDialog 에서 사용, window.matchMedia 없는 jsdom 환경)
jest.mock("@/hooks/useMediaQuery", () => ({
  useMediaQuery: jest.fn().mockReturnValue(true),
}));

const mockRouterRefresh = jest.fn();
jest.mock("next/navigation", () => ({
  useRouter: jest.fn(() => ({
    push: jest.fn(),
    refresh: mockRouterRefresh,
  })),
}));
jest.mock("sonner", () => ({
  toast: {
    success: jest.fn(),
    error: jest.fn(),
  },
}));

import { SettingsPageClient } from "@/app/(authenticated)/settings/_components/SettingsPageClient";
import { updateFamilyAction } from "@/actions/family/update-family-action";
import { setDefaultFamilyAction } from "@/actions/user/set-default-family-action";
import type { Family } from "@/types/family";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { toast } from "sonner";

const mockSetDefaultFamilyAction =
  setDefaultFamilyAction as jest.MockedFunction<typeof setDefaultFamilyAction>;
const mockUpdateFamilyAction = updateFamilyAction as jest.MockedFunction<
  typeof updateFamilyAction
>;

describe("SettingsPageClient", () => {
  const mockFamilies: Family[] = [
    {
      uuid: "family-1",
      name: "김씨네 가족",
      monthlyBudget: 1000000,
      categories: [],
      expenseCount: 10,
      memberCount: 1,
      categoryCount: 0,
      createdAt: "2024-01-01T00:00:00Z",
      updatedAt: "2024-01-01T00:00:00Z",
    },
    {
      uuid: "family-2",
      name: "이씨네 가족",
      monthlyBudget: 2000000,
      categories: [],
      expenseCount: 5,
      memberCount: 1,
      categoryCount: 0,
      createdAt: "2024-01-02T00:00:00Z",
      updatedAt: "2024-01-02T00:00:00Z",
    },
    {
      uuid: "family-3",
      name: "박씨네 가족",
      monthlyBudget: 0,
      categories: [],
      expenseCount: 0,
      memberCount: 0,
      categoryCount: 0,
      createdAt: "2024-01-03T00:00:00Z",
      updatedAt: "2024-01-03T00:00:00Z",
    },
  ];

  beforeEach(() => {
    jest.clearAllMocks();
    mockRefreshSession.mockResolvedValue(true);
  });

  describe("기본 가족 선택", () => {
    it("defaultFamilyUuid가 제공되면 해당 가족이 초기에 선택되어 있다", () => {
      render(
        <SettingsPageClient
          families={mockFamilies}
          defaultFamilyUuid="family-2"
          userName={null}
          userEmail={null}
          apiTokens={[]}
        />
      );

      // "이씨네 가족" 라디오 버튼이 선택되어 있는지 확인
      const radioButton = screen.getByRole("radio", {
        name: /이씨네 가족/i,
      }) as HTMLInputElement;
      expect(radioButton).toBeChecked();
    });

    it("defaultFamilyUuid가 null이면 아무것도 선택되지 않는다", () => {
      render(
        <SettingsPageClient families={mockFamilies} defaultFamilyUuid={null} userName={null} userEmail={null} apiTokens={[]} />
      );

      // 모든 라디오 버튼이 선택되지 않은 상태인지 확인
      const radioButtons = screen.getAllByRole("radio");
      radioButtons.forEach((radio) => {
        expect(radio).not.toBeChecked();
      });
    });

    it("현재 기본 가족에 '현재 기본' 배지가 표시된다", () => {
      render(
        <SettingsPageClient
          families={mockFamilies}
          defaultFamilyUuid="family-1"
          userName={null}
          userEmail={null}
          apiTokens={[]}
        />
      );

      // "현재 기본" 배지가 표시되는지 확인
      expect(screen.getByText("현재 기본")).toBeInTheDocument();
    });

    it("기본 가족이 아닌 항목에는 '현재 기본' 배지가 표시되지 않는다", () => {
      render(
        <SettingsPageClient
          families={mockFamilies}
          defaultFamilyUuid="family-1"
          userName={null}
          userEmail={null}
          apiTokens={[]}
        />
      );

      // "현재 기본" 배지는 1개만 있어야 함 (family-1에만)
      const badges = screen.getAllByText("현재 기본");
      expect(badges).toHaveLength(1);
    });
  });

  describe("기본 가족 변경", () => {
    it("헤더에서 가족을 바꾸면 '현재 기본' 배지가 바꾼 가족으로 옮겨진다", () => {
      const props = { families: mockFamilies, userName: null, userEmail: null, apiTokens: [] };
      const view = render(<SettingsPageClient {...props} defaultFamilyUuid="family-1" />);

      view.rerender(<SettingsPageClient {...props} defaultFamilyUuid="family-2" />);

      expect(screen.getByText("현재 기본").parentElement).toHaveTextContent("이씨네 가족");
      expect(screen.getByRole("radio", { name: /이씨네 가족/ })).toBeChecked();
    });

    it("다른 가족을 선택하고 저장할 수 있다", async () => {
      const user = userEvent.setup();
      mockSetDefaultFamilyAction.mockResolvedValueOnce({
        success: true,
        data: undefined,
      });

      render(
        <SettingsPageClient
          families={mockFamilies}
          defaultFamilyUuid="family-1"
          userName={null}
          userEmail={null}
          apiTokens={[]}
        />
      );

      // "이씨네 가족" 선택
      const radioButton = screen.getByRole("radio", {
        name: /이씨네 가족/i,
      });
      await user.click(radioButton);

      // 저장 버튼 클릭
      const saveButton = screen.getByRole("button", {
        name: /기본 가족으로 설정/i,
      });
      await user.click(saveButton);

      // API 호출 확인
      await waitFor(() => {
        expect(mockSetDefaultFamilyAction).toHaveBeenCalledWith("family-2");
      });
    });

    it.each([
      ["확인되지 않으면", () => mockRefreshSession.mockResolvedValue(false)],
      ["예외를 던지면", () => mockRefreshSession.mockRejectedValue(new Error("network"))],
    ])("화면 갱신이 %s 기본 가족은 바뀌었고 화면이 이전 가족일 수 있다고 알린다", async (_name, failRefresh) => {
      const user = userEvent.setup();
      mockSetDefaultFamilyAction.mockResolvedValueOnce({ success: true, data: undefined });
      failRefresh();
      render(
        <SettingsPageClient families={mockFamilies} defaultFamilyUuid="family-1" userName={null} userEmail={null} apiTokens={[]} />
      );

      await user.click(screen.getByRole("radio", { name: /이씨네 가족/i }));
      await user.click(screen.getByRole("button", { name: /기본 가족으로 설정/i }));

      await waitFor(() => {
        expect(toast.error).toHaveBeenCalledWith(
          "기본 가족은 바꿨지만 화면을 갱신하지 못했습니다. 이전 가족이 보이면 새로고침해 주세요.",
        );
      });
      expect(toast.success).not.toHaveBeenCalled();
      expect(screen.getByText("현재 기본").parentElement).toHaveTextContent("이씨네 가족");
      expect(mockRouterRefresh).toHaveBeenCalledTimes(1);
    });

    it("저장 응답을 받지 못하면 바뀌었는지 모른다고 알리고 화면을 서버의 선택에 맞춘다", async () => {
      const user = userEvent.setup();
      jest.spyOn(console, "error").mockImplementationOnce(() => undefined);
      mockSetDefaultFamilyAction.mockRejectedValueOnce(new Error("network"));
      render(
        <SettingsPageClient families={mockFamilies} defaultFamilyUuid="family-1" userName={null} userEmail={null} apiTokens={[]} />
      );

      await user.click(screen.getByRole("radio", { name: /이씨네 가족/i }));
      await user.click(screen.getByRole("button", { name: /기본 가족으로 설정/i }));

      await waitFor(() => {
        expect(toast.error).toHaveBeenCalledWith(
          "기본 가족이 바뀌었는지 확인하지 못했습니다. 새로고침해 지금 가족을 확인해 주세요.",
        );
      });
      expect(screen.getByText("현재 기본").parentElement).toHaveTextContent("김씨네 가족");
      expect(mockRouterRefresh).toHaveBeenCalledTimes(1);
    });

    it("같은 가족을 선택하면 저장 버튼이 비활성화된다", () => {
      render(
        <SettingsPageClient
          families={mockFamilies}
          defaultFamilyUuid="family-1"
          userName={null}
          userEmail={null}
          apiTokens={[]}
        />
      );

      // 저장 버튼이 비활성화되어 있는지 확인 (이미 현재 기본 가족이므로)
      const saveButton = screen.getByRole("button", {
        name: /기본 가족으로 설정/i,
      });
      expect(saveButton).toBeDisabled();
    });

    it("가족을 선택하지 않으면 저장 버튼이 비활성화된다", () => {
      render(
        <SettingsPageClient families={mockFamilies} defaultFamilyUuid={null} userName={null} userEmail={null} apiTokens={[]} />
      );

      const saveButton = screen.getByRole("button", {
        name: /기본 가족으로 설정/i,
      });
      expect(saveButton).toBeDisabled();
    });
  });

  describe("월 예산 설정", () => {
    it("모든 가족의 월 예산이 표시된다", () => {
      render(
        <SettingsPageClient
          families={mockFamilies}
          defaultFamilyUuid="family-1"
          userName={null}
          userEmail={null}
          apiTokens={[]}
        />
      );

      expect(screen.getByText("월 예산: ₩1,000,000")).toBeInTheDocument();
      expect(screen.getByText("월 예산: ₩2,000,000")).toBeInTheDocument();
      expect(screen.getByText("예산 미설정")).toBeInTheDocument();
    });

    it("예산 수정 버튼을 클릭하면 BudgetEditDialog 가 열린다", async () => {
      const user = userEvent.setup();

      render(
        <SettingsPageClient
          families={mockFamilies}
          defaultFamilyUuid="family-1"
          userName={null}
          userEmail={null}
          apiTokens={[]}
        />
      );

      // "김씨네 가족"의 수정 버튼 찾기
      const editButtons = screen.getAllByRole("button", { name: /수정/i });
      await user.click(editButtons[0]);

      // Dialog 안의 입력 필드 (type=number spinbutton) 가 표시되는지 확인
      const input = screen.getByRole("spinbutton");
      expect(input).toBeInTheDocument();
      expect(input).toHaveValue(1000000);
    });

    it("예산을 수정하고 저장할 수 있다", async () => {
      const user = userEvent.setup();
      mockUpdateFamilyAction.mockResolvedValueOnce({
        success: true,
        data: {
          uuid: "family-1",
          name: "김씨네 가족",
          monthlyBudget: 1500000,
          categories: [],
          expenseCount: 10,
          memberCount: 1,
          categoryCount: 0,
          createdAt: "2024-01-01T00:00:00Z",
          updatedAt: "2024-01-01T00:00:00Z",
        },
      });

      render(
        <SettingsPageClient
          families={mockFamilies}
          defaultFamilyUuid="family-1"
          userName={null}
          userEmail={null}
          apiTokens={[]}
        />
      );

      // 수정 버튼 클릭 → BudgetEditDialog 열림
      const editButtons = screen.getAllByRole("button", { name: /수정/i });
      await user.click(editButtons[0]);

      // Dialog 안의 입력 필드에 새 값 입력
      const input = screen.getByRole("spinbutton");
      await user.clear(input);
      await user.type(input, "1500000");

      // "저장" 버튼 클릭
      const saveButton = screen.getByRole("button", { name: /^저장$/ });
      await user.click(saveButton);

      // API 호출 확인
      await waitFor(() => {
        expect(mockUpdateFamilyAction).toHaveBeenCalledWith("family-1", {
          name: "김씨네 가족",
          monthlyBudget: 1500000,
        });
      });
    });
  });

  describe("가족 목록", () => {
    it("모든 가족이 목록에 표시된다", () => {
      render(
        <SettingsPageClient
          families={mockFamilies}
          defaultFamilyUuid="family-1"
          userName={null}
          userEmail={null}
          apiTokens={[]}
        />
      );

      // 모든 가족 이름이 화면에 표시되는지 확인 (여러 섹션에 나타날 수 있음)
      const allFamilyNames =
        screen.getAllByText(/김씨네 가족|이씨네 가족|박씨네 가족/);
      expect(allFamilyNames.length).toBeGreaterThanOrEqual(3);
    });

    it("가족 정보가 올바르게 표시된다", () => {
      render(
        <SettingsPageClient
          families={mockFamilies}
          defaultFamilyUuid="family-1"
          userName={null}
          userEmail={null}
          apiTokens={[]}
        />
      );

      expect(
        screen.getByText(/구성원 1명 · 카테고리 0개 · 지출 10건/)
      ).toBeInTheDocument();
      expect(
        screen.getByText(/구성원 1명 · 카테고리 0개 · 지출 5건/)
      ).toBeInTheDocument();
      expect(
        screen.getByText(/구성원 0명 · 카테고리 0개 · 지출 0건/)
      ).toBeInTheDocument();
    });
  });
});
