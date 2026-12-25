/** 헤더의 알림 종과 알림 화면에서, 다른 탭이 가족을 바꾼 뒤 이전 가족의 알림을 누르는 경우 */
const mockPush = jest.fn();
jest.mock("@/lib/client/navigation", () => ({ useAppRouter: () => ({ push: mockPush, isPending: false }) }));
jest.mock("@/lib/client/timezone-context", () => ({ useTimeZone: () => ({ timezone: "Asia/Seoul" }) }));
jest.mock("sonner", () => ({ toast: { error: jest.fn() } }));
jest.mock("@/actions/notification/get-notifications-action", () => ({ getNotificationsAction: jest.fn() }));
jest.mock("@/actions/notification/get-unread-count-action", () => ({ getUnreadCountAction: jest.fn() }));
jest.mock("@/actions/notification/mark-all-notifications-read-action", () => ({
  markAllNotificationsReadAction: jest.fn(),
}));
jest.mock("@/actions/notification/mark-notification-read-action", () => ({ markNotificationReadAction: jest.fn() }));
jest.mock("@/actions/notification/check-notification-family-action", () => ({
  checkNotificationFamilyAction: jest.fn(),
}));

import { checkNotificationFamilyAction } from "@/actions/notification/check-notification-family-action";
import { getNotificationsAction } from "@/actions/notification/get-notifications-action";
import { getUnreadCountAction } from "@/actions/notification/get-unread-count-action";
import { markNotificationReadAction } from "@/actions/notification/mark-notification-read-action";
import { NotificationsClient } from "@/app/(authenticated)/notifications/_components/NotificationsClient";
import { NotificationBell } from "@/components/notifications/NotificationBell";
import type { Notification } from "@/types/actions/notification";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { toast } from "sonner";

const NOTICE = "다른 곳에서 가족을 바꿔 알림을 열지 않았습니다. 지금 가족의 화면을 확인해 주세요.";
const mismatch = { success: false as const, error: { code: "F003" as const, message: NOTICE } };

const createNotification = (isRead: boolean): Notification => ({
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
  isRead,
  createdAt: "2026-10-01T00:00:00Z",
});

const findItem = () => screen.findByRole("button", { name: /예산 절반 사용/ });

async function openBell(notification: Notification) {
  jest.mocked(getNotificationsAction).mockResolvedValue({
    success: true,
    data: { notifications: [notification], unreadCount: 1, totalCount: 1 },
  });
  render(<NotificationBell familyUuid="family-1" />);
  await userEvent.click(await screen.findByRole("button", { name: "알림, 읽지 않은 알림 1개" }));
}

async function openPage(notification: Notification) {
  render(
    <NotificationsClient familyUuid="family-1" notifications={[notification]} failed={false} filter="all" />,
  );
}

beforeEach(() => {
  jest.clearAllMocks();
  jest.mocked(getUnreadCountAction).mockResolvedValue({ success: true, data: 1 });
});

describe.each([
  ["헤더의 알림 종", openBell],
  ["알림 화면", openPage],
])("%s", (place, open) => {
  it.each([
    ["읽지 않은", false],
    ["이미 읽은", true],
  ])("이전 가족의 %s 알림을 누르면 이동하지 않고 알린다", async (_name, isRead) => {
    jest.mocked(markNotificationReadAction).mockResolvedValue(mismatch);
    jest.mocked(checkNotificationFamilyAction).mockResolvedValue(mismatch);
    await open(createNotification(isRead));

    await userEvent.click(await findItem());

    await waitFor(() => expect(toast.error).toHaveBeenCalledWith(NOTICE));
    expect(toast.error).toHaveBeenCalledTimes(1);
    expect(mockPush).not.toHaveBeenCalled();
    if (place === "헤더의 알림 종") {
      await waitFor(() => expect(screen.queryByText("예산 절반 사용")).not.toBeInTheDocument());
      expect(screen.getByRole("button", { name: "알림, 읽지 않은 알림 1개" })).toBeInTheDocument();
    }
  });

  it.each([
    ["읽지 않은", false],
    ["이미 읽은", true],
  ])("같은 가족의 %s 알림을 누르면 알리지 않고 이동한다", async (_name, isRead) => {
    jest.mocked(markNotificationReadAction).mockResolvedValue({ success: true, data: createNotification(true) });
    jest.mocked(checkNotificationFamilyAction).mockResolvedValue({ success: true, data: undefined });
    await open(createNotification(isRead));

    await userEvent.click(await findItem());

    await waitFor(() => expect(mockPush).toHaveBeenCalledWith("/budget"));
    expect(toast.error).not.toHaveBeenCalled();
  });
});
