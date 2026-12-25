import { ActionError, ErrorCode } from "@/lib/errors";
import { requireScreenFamily } from "@/lib/server/auth/screen-family";

export const NOTIFICATION_FAMILY_CHANGED_MESSAGE =
  "다른 곳에서 가족을 바꿔 알림을 열지 않았습니다. 지금 가족의 화면을 확인해 주세요.";

/**
 * 누른 알림의 가족이 지금 고른 가족과 같을 때만 그 가족을 돌려준다 (저장소 루트의 docs/features/family-switch-race/design.md).
 * 대조와 화면 갱신은 저장과 같고, 저장이 아니라 알림을 연 상황이라 문구만 바꾼다.
 */
export async function requireNotificationFamily(
  notificationFamilyUuid: string
): Promise<string> {
  try {
    return await requireScreenFamily(notificationFamilyUuid);
  } catch (error) {
    if (
      error instanceof ActionError &&
      error.code === ErrorCode.NOT_FAMILY_MEMBER
    ) {
      throw new ActionError(
        ErrorCode.NOT_FAMILY_MEMBER,
        NOTIFICATION_FAMILY_CHANGED_MESSAGE
      );
    }
    throw error;
  }
}
