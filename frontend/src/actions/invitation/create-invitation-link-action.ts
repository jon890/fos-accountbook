/**
 * 초대 링크 생성 Server Action
 */

"use server";

import {
  handleActionError,
  successResult,
  type ActionResult,
} from "@/lib/errors";
import { requireAuth } from "@/lib/server/auth/auth-helpers";
import { requireScreenFamily } from "@/lib/server/auth/screen-family";
import { createInvitationLink } from "@/services/invitation/invitation-service";
import type { InvitationInfo } from "@/types/invitation";
import { toInvitationError } from "./_errors";

/** @param screenFamilyUuid 초대 창을 연 때의 화면 가족. 고른 가족과 다르면 만들지 않는다 (저장소 루트의 docs/features/family-switch-race/design.md) */
export async function createInvitationLinkAction(
  screenFamilyUuid: string
): Promise<ActionResult<InvitationInfo>> {
  try {
    await requireAuth();
    const familyUuid = await requireScreenFamily(screenFamilyUuid);
    const invitation = await createInvitationLink(familyUuid);
    return successResult(invitation);
  } catch (error) {
    return handleActionError(toInvitationError(error), "초대 링크 생성에 실패했습니다");
  }
}
