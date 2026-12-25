/**
 * 활성 초대 링크 목록 조회 Server Action
 */

"use server";

import {
  handleActionError,
  successResult,
  type ActionResult,
} from "@/lib/errors";
import { requireAuth } from "@/lib/server/auth/auth-helpers";
import { requireScreenFamily } from "@/lib/server/auth/screen-family";
import { getActiveInvitations } from "@/services/invitation/invitation-service";
import type { InvitationInfo } from "@/types/invitation";
import { toInvitationError } from "./_errors";

/**
 * 조회지만 화면의 가족을 대조한다. 목록의 링크를 복사해 보내면 그 가족에 사람이 들어오기 때문이다 (저장소 루트의 docs/features/family-switch-race/design.md).
 *
 * @param screenFamilyUuid 초대 창을 연 때의 화면 가족
 */
export async function getActiveInvitationsAction(
  screenFamilyUuid: string
): Promise<ActionResult<InvitationInfo[]>> {
  try {
    await requireAuth();
    const familyUuid = await requireScreenFamily(screenFamilyUuid);
    const invitations = await getActiveInvitations(familyUuid);
    return successResult(invitations);
  } catch (error) {
    return handleActionError(toInvitationError(error), "초대 목록을 불러오는데 실패했습니다");
  }
}
