import { ActionError, ErrorCode } from "@/lib/errors";
import { getSelectedFamilyUuid } from "@/lib/server/auth/auth-helpers";
import { revalidatePath } from "next/cache";

export const FAMILY_CHANGED_MESSAGE =
  "다른 곳에서 가족을 바꿔 저장하지 않았습니다. 지금 가족의 화면을 확인하고 다시 입력해 주세요.";

/**
 * 화면이 보던 가족이 지금 고른 가족과 같을 때만 그 가족을 돌려준다 (ADR-F44).
 *
 * 고른 가족은 탭이 함께 쓰는 쿠키에 있다. 다른 탭에서 가족을 바꾸면 이 탭은 이전 가족을 보이는 채로 새 가족에 저장할 수 있다.
 * 다르면 저장하지 않도록 F003 을 던지고, 액션의 응답에 지금 가족의 화면을 실어 보낸다.
 *
 * `undefined` 는 화면이 가족을 보내지 않은 호출이라 대조하지 않는다. 화면의 가족을 보낼 수 있는 액션은 받지 못한 값을 빈 문자열로 넘겨 거절한다.
 */
export async function requireScreenFamily(
  screenFamilyUuid: string | undefined
): Promise<string> {
  const familyUuid = await getSelectedFamilyUuid();
  if (!familyUuid) {
    throw ActionError.familyNotSelected();
  }
  if (screenFamilyUuid !== undefined && screenFamilyUuid !== familyUuid) {
    revalidatePath("/", "layout");
    throw new ActionError(ErrorCode.NOT_FAMILY_MEMBER, FAMILY_CHANGED_MESSAGE);
  }
  return familyUuid;
}
