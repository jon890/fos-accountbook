"use server";

import {
  handleActionError,
  successResult,
  type ActionResult,
} from "@/lib/errors";
import { requireAuth } from "@/lib/server/auth/auth-helpers";
import { requireNotificationFamily } from "./_notification-family";

/**
 * 이미 읽은 알림을 열기 전에 알림의 가족이 지금 고른 가족인지 확인합니다.
 * 읽지 않은 알림은 읽음 처리가 같은 확인을 하므로 부르지 않습니다.
 */
export async function checkNotificationFamilyAction(
  familyUuid: string
): Promise<ActionResult<void>> {
  try {
    await requireAuth();
    await requireNotificationFamily(familyUuid);
    return successResult(undefined);
  } catch (error) {
    return handleActionError(error, "알림의 가족을 확인하지 못했습니다");
  }
}
