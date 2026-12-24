jest.mock("next/navigation", () => ({
  redirect: jest.fn((url: string) => {
    throw new Error(`redirect:${url}`);
  }),
}));
jest.mock("@/lib/client/navigation", () => ({ useAppRouter: () => ({ push: jest.fn(), isPending: false }) }));
jest.mock("@/lib/server/auth", () => ({ auth: jest.fn() }));
jest.mock("@/lib/server/auth/auth-helpers", () => ({ getSelectedFamilyUuid: jest.fn() }));
jest.mock("@/actions/notification/get-notifications-action", () => ({ getNotificationsAction: jest.fn() }));
jest.mock("@/actions/notification/get-unread-count-action", () => ({ getUnreadCountAction: jest.fn() }));
jest.mock("@/actions/notification/mark-all-notifications-read-action", () => ({
  markAllNotificationsReadAction: jest.fn(),
}));
jest.mock("@/components/notifications/NotificationItem", () => ({
  NotificationItem: ({ notification }: { notification: { title: string } }) => <p>{notification.title}</p>,
}));

import { getNotificationsAction } from "@/actions/notification/get-notifications-action";
import { getUnreadCountAction } from "@/actions/notification/get-unread-count-action";
import NotificationsPage from "@/app/(authenticated)/notifications/page";
import { NotificationBell } from "@/components/notifications/NotificationBell";
import { NotificationList } from "@/components/notifications/NotificationList";
import { auth } from "@/lib/server/auth";
import { getSelectedFamilyUuid } from "@/lib/server/auth/auth-helpers";
import type { Notification } from "@/types/actions/notification";
import { act, render, screen } from "@testing-library/react";

const failure = { success: false as const, error: { code: "C001" as const, message: "조회 실패" } };
const empty = { success: true as const, data: { notifications: [], unreadCount: 0, totalCount: 0 } };
const notification: Notification = {
  notificationUuid: "notification-1",
  familyUuid: "family-1",
  userUuid: null,
  type: "BUDGET_50_EXCEEDED",
  typeDisplayName: "예산",
  title: "예산 절반 사용",
  message: "",
  referenceUuid: null,
  referenceType: null,
  yearMonth: "2026-10",
  isRead: false,
  createdAt: "2026-10-01T00:00:00Z",
};
const FAILED_TEXT = "알림을 불러오지 못했어요";
const FAILED_COUNT_LABEL = "알림, 읽지 않은 알림 수를 불러오지 못했어요";

beforeEach(() => {
  jest.clearAllMocks();
  (auth as jest.Mock).mockResolvedValue({ user: {} });
  jest.mocked(getSelectedFamilyUuid).mockResolvedValue("family-1");
  jest.spyOn(console, "error").mockImplementation(() => {});
});

afterEach(() => {
  jest.useRealTimers();
  jest.restoreAllMocks();
});

describe("알림 화면", () => {
  const page = (filter?: string) => NotificationsPage({ searchParams: Promise.resolve({ filter }) });

  it.each([
    ["all", "알림이 없어요"],
    ["unread", "안 읽은 알림이 없어요"],
  ])("%s 탭에서 조회가 실패하면 알림이 없다고 하지 않고 실패를 보인다", async (filter, emptyText) => {
    jest.mocked(getNotificationsAction).mockResolvedValue(failure);

    render(await page(filter));

    expect(screen.getByText(FAILED_TEXT)).toBeInTheDocument();
    expect(screen.queryByText(emptyText)).not.toBeInTheDocument();
  });

  it("알림이 실제로 없으면 실패 문구 없이 없다고 보인다", async () => {
    jest.mocked(getNotificationsAction).mockResolvedValue(empty);

    render(await page());

    expect(screen.getByText("알림이 없어요")).toBeInTheDocument();
    expect(screen.queryByText(FAILED_TEXT)).not.toBeInTheDocument();
  });

  it("실패한 뒤 다시 받으면 실패 문구 대신 받은 알림을 보인다", async () => {
    jest.mocked(getNotificationsAction).mockResolvedValueOnce(failure);
    const view = render(await page());

    jest.mocked(getNotificationsAction).mockResolvedValueOnce({
      success: true,
      data: { notifications: [notification], unreadCount: 1, totalCount: 1 },
    });
    view.rerender(await page());

    expect(screen.getByText("예산 절반 사용")).toBeInTheDocument();
    expect(screen.queryByText(FAILED_TEXT)).not.toBeInTheDocument();
  });

  it("인증 만료는 로그인으로 보낸다", async () => {
    jest.mocked(getNotificationsAction).mockResolvedValue({
      success: false,
      error: { code: "A002", message: "만료" },
    });

    await expect(page()).rejects.toThrow("redirect:/auth/signin?error=auth");
  });
});

describe("헤더 알림 창", () => {
  it("목록 조회가 실패하면 알림이 없다고 하지 않고 실패를 보인다", async () => {
    jest.mocked(getNotificationsAction).mockResolvedValue(failure);

    render(<NotificationList familyUuid="family-1" />);

    expect(await screen.findByText(FAILED_TEXT)).toBeInTheDocument();
    expect(screen.queryByText("알림이 없어요")).not.toBeInTheDocument();
  });

  it("목록 요청이 끊겨도 불러오는 중에 멈추지 않고 실패를 보인다", async () => {
    jest.mocked(getNotificationsAction).mockRejectedValue(new Error("network"));

    render(<NotificationList familyUuid="family-1" />);

    expect(await screen.findByText(FAILED_TEXT)).toBeInTheDocument();
  });
});

describe("헤더 알림 종의 읽지 않은 수", () => {
  it("조회가 실패하면 읽지 않은 알림이 없는 것과 다르게 보인다", async () => {
    jest.mocked(getUnreadCountAction).mockResolvedValue(failure);

    render(<NotificationBell familyUuid="family-1" />);

    expect(await screen.findByRole("button", { name: FAILED_COUNT_LABEL })).toHaveTextContent("?");
  });

  it("요청이 끊긴 뒤 다음 갱신에서 받으면 받은 수를 보인다", async () => {
    jest.useFakeTimers();
    jest.mocked(getUnreadCountAction)
      .mockRejectedValueOnce(new Error("network"))
      .mockResolvedValueOnce({ success: true, data: 3 });

    render(<NotificationBell familyUuid="family-1" />);
    await act(async () => {});
    expect(screen.getByRole("button", { name: FAILED_COUNT_LABEL })).toBeInTheDocument();

    await act(async () => jest.advanceTimersByTime(60000));
    expect(screen.getByRole("button", { name: "알림, 읽지 않은 알림 3개" })).toHaveTextContent("3");
  });

  it("읽지 않은 알림이 실제로 없으면 표시를 붙이지 않는다", async () => {
    jest.mocked(getUnreadCountAction).mockResolvedValue({ success: true, data: 0 });

    render(<NotificationBell familyUuid="family-1" />);
    await act(async () => {});

    expect(screen.getByRole("button", { name: "알림" })).toHaveTextContent("");
  });
});
