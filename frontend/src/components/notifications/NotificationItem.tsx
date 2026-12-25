"use client";

import { useState } from "react";
import { AlertTriangle, AlertCircle, CalendarClock, TrendingUp, XCircle } from "lucide-react";
import { toast } from "sonner";
import { cn } from "@/lib/client/utils";
import { useAppRouter } from "@/lib/client/navigation";
import { useTimeZone } from "@/lib/client/timezone-context";
import { checkNotificationFamilyAction } from "@/actions/notification/check-notification-family-action";
import { markNotificationReadAction } from "@/actions/notification/mark-notification-read-action";
import { closeIfFamilyMismatch } from "@/components/transactions/dialogs/family-mismatch";
import type {
  Notification,
  NotificationType,
} from "@/types/actions/notification";

interface NotificationItemProps {
  notification: Notification;
  onRead?: (notificationUuid: string) => void;
  /** 이동하거나 가족이 달라 열지 않았을 때 부른다. 헤더의 알림 창을 닫는다 */
  onNavigate?: () => void;
}

/** 누르면 이동할 화면. 없는 종류는 읽음으로만 바꾼다 */
const DESTINATION: Partial<Record<NotificationType, string>> = {
  BUDGET_50_EXCEEDED: "/budget",
  BUDGET_80_EXCEEDED: "/budget",
  BUDGET_100_EXCEEDED: "/budget",
  RECURRING_EXPENSE_DUE: "/transactions?tab=recurring",
};

// 2단계 톤 매핑
type NotificationTone = "warning" | "expense" | "brand";

const getNotificationTone = (type: NotificationType): NotificationTone => {
  if (type === "BUDGET_100_EXCEEDED") return "expense";
  if (type === "BUDGET_50_EXCEEDED" || type === "BUDGET_80_EXCEEDED") return "warning";
  return "brand";
};

const TONE_BG: Record<NotificationTone, string> = {
  warning: "bg-warning/10",
  expense: "bg-expense/10",
  brand:   "bg-brand-50",
};

const TONE_FG: Record<NotificationTone, string> = {
  warning: "text-warning",
  expense: "text-expense",
  brand:   "text-brand-700",
};

const getNotificationIcon = (type: NotificationType) => {
  const tone = getNotificationTone(type);
  const fgClass = TONE_FG[tone];
  switch (type) {
    case "BUDGET_50_EXCEEDED":
      return <AlertTriangle className={`w-5 h-5 ${fgClass}`} />;
    case "BUDGET_80_EXCEEDED":
      return <AlertCircle className={`w-5 h-5 ${fgClass}`} />;
    case "BUDGET_100_EXCEEDED":
      return <XCircle className={`w-5 h-5 ${fgClass}`} />;
    case "RECURRING_EXPENSE_DUE":
      return <CalendarClock aria-hidden="true" data-icon="recurring-expense-due" className={`w-5 h-5 ${fgClass}`} />;
    case "RECURRING_INCOME_CREATED":
      return <TrendingUp aria-hidden="true" data-icon="recurring-income" className={`w-5 h-5 ${fgClass}`} />;
    default:
      return <AlertCircle className={`w-5 h-5 ${fgClass}`} />;
  }
};

const formatDate = (dateString: string, timezone: string) => {
  const date = new Date(dateString);
  const now = new Date();
  const diffMs = now.getTime() - date.getTime();
  const diffMins = Math.floor(diffMs / 60000);
  const diffHours = Math.floor(diffMs / 3600000);
  const diffDays = Math.floor(diffMs / 86400000);

  if (diffMins < 1) return "방금 전";
  if (diffMins < 60) return `${diffMins}분 전`;
  if (diffHours < 24) return `${diffHours}시간 전`;
  if (diffDays < 7) return `${diffDays}일 전`;

  return date.toLocaleDateString("ko-KR", {
    timeZone: timezone,
    month: "long",
    day: "numeric",
  });
};

export function NotificationItem({
  notification,
  onRead,
  onNavigate,
}: NotificationItemProps) {
  const [isOpening, setIsOpening] = useState(false);
  const { timezone } = useTimeZone();
  const router = useAppRouter();
  const isBusy = isOpening || router.isPending;

  /** 가족이 다르면 알리고 false 를 돌려준다. 확인하지 못했으면 열 수 있는 것으로 본다 */
  const checkFamily = async () => {
    try {
      const result = await checkNotificationFamilyAction(notification.familyUuid);
      return result.success || !closeIfFamilyMismatch(result.error, () => onNavigate?.());
    } catch {
      return true;
    }
  };

  /** 읽음으로 바꾼다. 가족이 다를 때만 false 를 돌려주고, 다른 이유로 실패하면 알리기만 한다 */
  const markRead = async () => {
    try {
      const result = await markNotificationReadAction(
        notification.familyUuid,
        notification.notificationUuid,
      );
      if (result.success) {
        onRead?.(notification.notificationUuid);
        return true;
      }
      if (closeIfFamilyMismatch(result.error, () => onNavigate?.())) return false;
    } catch {
      // 아래에서 다른 실패와 함께 알린다
    }
    toast.error("알림 읽음 처리에 실패했어요. 다시 시도해 주세요.");
    return true;
  };

  const handleClick = async () => {
    if (isBusy) return;

    setIsOpening(true);
    const canOpen = notification.isRead ? await checkFamily() : await markRead();
    setIsOpening(false);

    // 읽음 처리나 가족 확인이 실패해도 이동은 한다. 사용자가 가려던 곳은 그 화면이다.
    const destination = DESTINATION[notification.type];
    if (canOpen && destination) {
      router.push(destination);
      onNavigate?.();
    }
  };

  return (
    <button
      onClick={handleClick}
      disabled={isBusy}
      aria-busy={isBusy}
      className={cn(
        "w-full p-3 text-left transition-colors hover:bg-bg-muted disabled:cursor-wait disabled:opacity-60 md:p-4",
        !notification.isRead && "bg-brand-50/50"
      )}
    >
      <div className="flex gap-3">
        {/* 아이콘 */}
        <div
          className={cn(
            "flex-shrink-0 w-10 h-10 rounded-full flex items-center justify-center border",
            TONE_BG[getNotificationTone(notification.type)],
            "border-transparent"
          )}
        >
          {getNotificationIcon(notification.type)}
        </div>

        {/* 내용 */}
        <div className="flex-1 min-w-0">
          <div className="flex items-start justify-between gap-2 mb-1">
            <h4
              className={cn(
                "text-sm font-semibold truncate",
                !notification.isRead ? "text-fg" : "text-fg-muted"
              )}
            >
              {notification.title}
            </h4>
            {!notification.isRead && (
              <div className="flex-shrink-0 w-2 h-2 bg-brand-500 rounded-full mt-1" />
            )}
          </div>
          <p
            className={cn(
              "text-xs mb-2 line-clamp-2",
              !notification.isRead ? "text-fg-muted" : "text-fg-subtle"
            )}
          >
            {notification.message}
          </p>
          <time className="text-xs text-fg-subtle">
            {formatDate(notification.createdAt, timezone)}
          </time>
        </div>
      </div>
    </button>
  );
}
