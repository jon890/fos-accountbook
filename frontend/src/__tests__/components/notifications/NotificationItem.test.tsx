import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { NotificationItem } from "@/components/notifications/NotificationItem";
import { checkNotificationFamilyAction } from "@/actions/notification/check-notification-family-action";
import { markNotificationReadAction } from "@/actions/notification/mark-notification-read-action";
import { useAppRouter } from "@/lib/client/navigation";
import { toast } from "sonner";
import { ErrorCode } from "@/lib/errors";
import type { ActionResult } from "@/lib/errors";
import type { Notification } from "@/types/actions/notification";

jest.mock("@/actions/notification/mark-notification-read-action", () => ({
  markNotificationReadAction: jest.fn(),
}));
jest.mock("@/actions/notification/check-notification-family-action", () => ({
  checkNotificationFamilyAction: jest.fn(),
}));
jest.mock("@/lib/client/navigation", () => ({ useAppRouter: jest.fn() }));
jest.mock("@/lib/client/timezone-context", () => ({
  useTimeZone: () => ({ timezone: "Asia/Seoul" }),
}));
jest.mock("sonner", () => ({ toast: { error: jest.fn() } }));

const mockPush = jest.fn();
const mockMarkNotificationReadAction = jest.mocked(markNotificationReadAction);
const mockCheckNotificationFamilyAction = jest.mocked(checkNotificationFamilyAction);
const mockUseAppRouter = jest.mocked(useAppRouter);

const createNotification = (overrides: Partial<Notification> = {}): Notification => ({
  notificationUuid: "notification-1",
  familyUuid: "family-1",
  userUuid: "user-1",
  type: "BUDGET_80_EXCEEDED",
  typeDisplayName: "예산 알림",
  title: "예산 사용량 알림",
  message: "예산의 80%를 사용했습니다.",
  referenceUuid: "budget-1",
  referenceType: "BUDGET",
  yearMonth: "2026-10",
  isRead: false,
  createdAt: "2026-10-01T00:00:00.000Z",
  ...overrides,
});

beforeEach(() => {
  jest.clearAllMocks();
  mockUseAppRouter.mockReturnValue({
    isPending: false,
    push: mockPush,
    replace: jest.fn(),
    refresh: jest.fn(),
    back: jest.fn(),
    forward: jest.fn(),
    prefetch: jest.fn(),
    bfcacheId: "test-bfcache-id",
  } as ReturnType<typeof useAppRouter>);
  mockMarkNotificationReadAction.mockResolvedValue({
    success: true,
    data: createNotification({ isRead: true }),
  });
  mockCheckNotificationFamilyAction.mockResolvedValue({ success: true, data: undefined });
});

describe("NotificationItem", () => {
  it("안 읽은 예산 알림을 읽음 처리한 뒤 예산 화면으로 이동한다", async () => {
    const onRead = jest.fn();
    const onNavigate = jest.fn();
    render(
      <NotificationItem
        notification={createNotification()}
        onRead={onRead}
        onNavigate={onNavigate}
      />,
    );

    await userEvent.setup().click(screen.getByRole("button"));

    await waitFor(() => expect(mockPush).toHaveBeenCalledWith("/budget"));
    expect(mockMarkNotificationReadAction).toHaveBeenCalledWith("family-1", "notification-1");
    expect(onRead).toHaveBeenCalledWith("notification-1");
    expect(onNavigate).toHaveBeenCalledTimes(1);
  });

  it("다른 종류의 알림은 읽음 처리만 하고 이동하지 않는다", async () => {
    render(
      <NotificationItem
        notification={createNotification({ type: "RECURRING_EXPENSE_CREATED" })}
      />,
    );

    await userEvent.setup().click(screen.getByRole("button"));

    await waitFor(() => expect(mockMarkNotificationReadAction).toHaveBeenCalled());
    expect(mockPush).not.toHaveBeenCalled();
  });

  it("읽음 처리에 실패해도 오류를 알리고 예산 화면으로 이동한다", async () => {
    mockMarkNotificationReadAction.mockResolvedValue({
      success: false,
      error: { code: ErrorCode.NOTIFICATION_READ_FAILED, message: "읽음 처리 실패" },
    });
    const onNavigate = jest.fn();
    render(<NotificationItem notification={createNotification()} onNavigate={onNavigate} />);

    await userEvent.setup().click(screen.getByRole("button"));

    await waitFor(() =>
      expect(toast.error).toHaveBeenCalledWith("알림 읽음 처리에 실패했어요. 다시 시도해 주세요."),
    );
    expect(mockPush).toHaveBeenCalledWith("/budget");
    expect(onNavigate).toHaveBeenCalled();
  });

  it("이미 읽은 예산 알림은 읽음 처리 없이 바로 예산 화면으로 이동한다", async () => {
    render(<NotificationItem notification={createNotification({ isRead: true })} />);

    await userEvent.setup().click(screen.getByRole("button"));

    await waitFor(() => expect(mockPush).toHaveBeenCalledWith("/budget"));
    expect(mockCheckNotificationFamilyAction).toHaveBeenCalledWith("family-1");
    expect(mockMarkNotificationReadAction).not.toHaveBeenCalled();
  });

  it("이미 읽은 알림의 가족을 확인하지 못하면 알리지 않고 예산 화면으로 이동한다", async () => {
    mockCheckNotificationFamilyAction.mockRejectedValue(new Error("network"));
    render(<NotificationItem notification={createNotification({ isRead: true })} />);

    await userEvent.setup().click(screen.getByRole("button"));

    await waitFor(() => expect(mockPush).toHaveBeenCalledWith("/budget"));
    expect(toast.error).not.toHaveBeenCalled();
  });

  it("이미 읽은 알림의 가족 확인이 다른 이유로 거절되면 알리지 않고 예산 화면으로 이동한다", async () => {
    mockCheckNotificationFamilyAction.mockResolvedValue({
      success: false,
      error: { code: ErrorCode.SESSION_EXPIRED, message: "세션이 만료되었습니다" },
    });
    render(<NotificationItem notification={createNotification({ isRead: true })} />);

    await userEvent.setup().click(screen.getByRole("button"));

    await waitFor(() => expect(mockPush).toHaveBeenCalledWith("/budget"));
    expect(toast.error).not.toHaveBeenCalled();
  });

  it.each([false, true])(
    "이동할 화면이 없는 알림도 가족이 다르면 읽음으로 바꾸지 않고 알린다 (읽음: %s)",
    async (isRead) => {
      const mismatch = {
        success: false as const,
        error: { code: ErrorCode.NOT_FAMILY_MEMBER, message: "가족이 다릅니다" },
      };
      mockMarkNotificationReadAction.mockResolvedValue(mismatch);
      mockCheckNotificationFamilyAction.mockResolvedValue(mismatch);
      const onRead = jest.fn();
      render(
        <NotificationItem
          notification={createNotification({ type: "RECURRING_INCOME_CREATED", isRead })}
          onRead={onRead}
        />,
      );

      await userEvent.setup().click(screen.getByRole("button"));

      await waitFor(() => expect(toast.error).toHaveBeenCalledWith("가족이 다릅니다"));
      expect(onRead).not.toHaveBeenCalled();
      expect(mockPush).not.toHaveBeenCalled();
    },
  );

  it("읽음 처리와 화면 이동 대기 중에는 다시 누를 수 없다", async () => {
    let resolveRead: ((result: ActionResult<Notification>) => void) | undefined;
    mockMarkNotificationReadAction.mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          resolveRead = resolve;
        }),
    );
    render(<NotificationItem notification={createNotification()} />);

    const button = screen.getByRole("button");
    await userEvent.setup().click(button);

    await waitFor(() => expect(button).toBeDisabled());
    expect(button).toHaveAttribute("aria-busy", "true");

    resolveRead?.({ success: true, data: createNotification({ isRead: true }) });
    await waitFor(() => expect(button).not.toBeDisabled());
  });

  it("화면 이동 대기 중에는 버튼을 비활성화한다", () => {
    mockUseAppRouter.mockReturnValue({
      isPending: true,
      push: mockPush,
      replace: jest.fn(),
      refresh: jest.fn(),
      back: jest.fn(),
      forward: jest.fn(),
      prefetch: jest.fn(),
      bfcacheId: "test-bfcache-id",
    } as ReturnType<typeof useAppRouter>);
    render(<NotificationItem notification={createNotification({ isRead: true })} />);

    expect(screen.getByRole("button")).toBeDisabled();
    expect(screen.getByRole("button")).toHaveAttribute("aria-busy", "true");
  });

  describe("납부 예정 알림", () => {
    const due = (overrides: Partial<Notification> = {}) =>
      createNotification({
        type: "RECURRING_EXPENSE_DUE",
        title: "고정비 납부 예정",
        message: "7일 안에 낼 고정비가 있어요: 자동차세(1월 3일)",
        referenceUuid: null,
        referenceType: null,
        ...overrides,
      });

    it("누르면 읽음 처리한 뒤 정기 등록 화면으로 이동한다", async () => {
      const onRead = jest.fn();
      const onNavigate = jest.fn();
      const { container } = render(
        <NotificationItem notification={due()} onRead={onRead} onNavigate={onNavigate} />,
      );
      expect(screen.getByText("7일 안에 낼 고정비가 있어요: 자동차세(1월 3일)")).toBeInTheDocument();
      expect(container.querySelector('[data-icon="recurring-expense-due"]')).not.toBeNull();

      await userEvent.setup().click(screen.getByRole("button"));

      await waitFor(() => expect(mockPush).toHaveBeenCalledWith("/transactions?tab=recurring"));
      expect(onRead).toHaveBeenCalledWith("notification-1");
      expect(onNavigate).toHaveBeenCalledTimes(1);
    });

    it("이미 읽었으면 읽음 처리 없이 정기 등록 화면으로 이동한다", async () => {
      render(<NotificationItem notification={due({ isRead: true })} />);

      await userEvent.setup().click(screen.getByRole("button"));

      await waitFor(() => expect(mockPush).toHaveBeenCalledWith("/transactions?tab=recurring"));
      expect(mockMarkNotificationReadAction).not.toHaveBeenCalled();
    });

    it("읽음 처리에 실패해도 정기 등록 화면으로 이동한다", async () => {
      mockMarkNotificationReadAction.mockRejectedValue(new Error("network"));
      render(<NotificationItem notification={due()} />);

      await userEvent.setup().click(screen.getByRole("button"));

      await waitFor(() => expect(mockPush).toHaveBeenCalledWith("/transactions?tab=recurring"));
      expect(toast.error).toHaveBeenCalled();
    });
  });

  it("반복 수입 알림은 수입 아이콘으로 보이고 누르면 읽음 처리만 한다", async () => {
    const onRead = jest.fn();
    const { container } = render(
      <NotificationItem
        notification={createNotification({
          type: "RECURRING_INCOME_CREATED",
          title: "반복 수입 자동 기록",
          message: "오늘 반복 수입 2건이 자동으로 기록되었습니다.",
          referenceUuid: null,
          referenceType: null,
        })}
        onRead={onRead}
      />,
    );

    expect(screen.getByText("오늘 반복 수입 2건이 자동으로 기록되었습니다.")).toBeInTheDocument();
    expect(container.querySelector('[data-icon="recurring-income"]')).not.toBeNull();

    await userEvent.setup().click(screen.getByRole("button"));

    await waitFor(() => expect(onRead).toHaveBeenCalledWith("notification-1"));
    expect(mockPush).not.toHaveBeenCalled();
  });
});
