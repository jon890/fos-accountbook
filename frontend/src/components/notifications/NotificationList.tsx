"use client";

import { useState, useEffect } from "react";
import Link from "next/link";
import { toast } from "sonner";
import { Button } from "@/components/ui/button";
import { CheckCheck, Bell } from "lucide-react";
import { NotificationItem } from "./NotificationItem";
import { getNotificationsAction } from "@/actions/notification/get-notifications-action";
import { markAllNotificationsReadAction } from "@/actions/notification/mark-all-notifications-read-action";
import type { Notification } from "@/types/actions/notification";

interface NotificationListProps {
  familyUuid: string;
  onNotificationRead?: () => void;
  onAllRead?: () => void;
  onLinkClick?: () => void;
}

export function NotificationList({
  familyUuid,
  onNotificationRead,
  onAllRead,
  onLinkClick,
}: NotificationListProps) {
  const [notifications, setNotifications] = useState<Notification[]>([]);
  const [loading, setLoading] = useState(true);
  const [failed, setFailed] = useState(false);
  const [markingAllRead, setMarkingAllRead] = useState(false);

  useEffect(() => {
    if (!familyUuid) return;

    const fetchNotifications = async () => {
      setLoading(true);
      try {
        const result = await getNotificationsAction(familyUuid);
        setNotifications(result.success ? result.data.notifications : []);
        setFailed(!result.success);
      } catch {
        setNotifications([]);
        setFailed(true);
      } finally {
        setLoading(false);
      }
    };

    fetchNotifications();
  }, [familyUuid]);

  const handleMarkAllRead = async () => {
    setMarkingAllRead(true);
    const result = await markAllNotificationsReadAction(familyUuid);
    if (result.success) {
      setNotifications((prev) => prev.map((n) => ({ ...n, isRead: true })));
      onAllRead?.();
    } else {
      toast.error("알림 읽음 처리에 실패했어요. 다시 시도해 주세요.");
    }
    setMarkingAllRead(false);
  };

  const handleNotificationRead = (notificationUuid: string) => {
    setNotifications((prev) =>
      prev.map((n) =>
        n.notificationUuid === notificationUuid ? { ...n, isRead: true } : n
      )
    );
    onNotificationRead?.();
  };

  const unreadCount = notifications.filter((n) => !n.isRead).length;

  if (loading) {
    return (
      <div className="p-4 text-center text-fg-muted">
        <p>알림을 불러오는 중...</p>
      </div>
    );
  }

  // Bell Popover 전용: 최근 10개만 표시
  const recentNotifications = notifications.slice(0, 10);

  return (
    // 목록이 길면 가운데 영역만 줄어들어 스크롤한다. Radix ScrollArea 는 부모 높이가 확정돼야
    // 줄어드는데, 이 카드는 최대 높이만 정해 두어 목록이 카드 밖과 아래 「전체 보기」 위로 그려졌다.
    <div className="flex max-h-[min(500px,var(--radix-popover-content-available-height,500px))] flex-col overflow-hidden">
      {/* 헤더 */}
      <div className="flex items-center justify-between px-4 py-3 border-b border-border">
        <h3 className="font-semibold text-lg">알림</h3>
        {unreadCount > 0 && (
          <Button
            variant="ghost"
            size="sm"
            onClick={handleMarkAllRead}
            disabled={markingAllRead}
            className="h-8 text-xs"
          >
            <CheckCheck className="w-4 h-4 mr-1" />
            모두 읽음
          </Button>
        )}
      </div>

      {/* 알림 목록 */}
      <div className="min-h-0 flex-1 overflow-y-auto overscroll-contain">
        {failed && (
          <p className="p-6 text-center text-sm text-fg-muted md:p-8">
            알림을 불러오지 못했어요
          </p>
        )}
        {!failed && recentNotifications.length === 0 && (
          <div className="p-6 text-center md:p-8">
            <div className="w-16 h-16 rounded-full bg-brand-50 mx-auto mb-3 flex items-center justify-center">
              <Bell className="w-8 h-8 text-brand-500 opacity-85" />
            </div>
            <p className="text-sm font-semibold text-fg">알림이 없어요</p>
            <p className="text-xs text-fg-muted mt-1">예산 80% / 100% 초과 시 알려드릴게요</p>
          </div>
        )}
        {recentNotifications.length > 0 && (
          <div data-slot="notification-list" className="divide-y">
            {recentNotifications.map((notification) => (
              <NotificationItem
                key={notification.notificationUuid}
                notification={notification}
                onRead={handleNotificationRead}
                onNavigate={onLinkClick}
              />
            ))}
          </div>
        )}
      </div>

      {/* 전체보기 링크 */}
      <div className="border-t border-border px-4 py-2.5 bg-bg-muted">
        <Link
          href="/notifications"
          onClick={onLinkClick}
          className="block text-center text-sm font-semibold text-brand-700 hover:text-brand-800"
        >
          전체 보기 →
        </Link>
      </div>
    </div>
  );
}
