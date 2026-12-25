import { ActionError, ErrorCode } from "@/lib/errors";
import { getSelectedFamilyUuid } from "@/lib/server/auth/auth-helpers";
import { revalidatePath } from "next/cache";

export const FAMILY_CHANGED_MESSAGE =
  "다른 곳에서 가족을 바꿔 저장하지 않았습니다. 지금 가족의 화면을 확인하고 다시 입력해 주세요.";

/**
 * 화면이 보던 가족이 지금 고른 가족과 같을 때만 그 가족을 돌려준다 (저장소 루트의 docs/features/family-switch-race/design.md).
 *
 * 고른 가족은 탭이 함께 쓰는 쿠키에 있다. 다른 탭에서 가족을 바꾸면 이 탭은 이전 가족을 보이는 채로 새 가족에 저장할 수 있다.
 * 다르면 저장하지 않도록 F003 을 던지고, 액션의 응답에 지금 가족의 화면을 실어 보낸다.
 *
 * 등록과 수정 액션만 부른다. 화면의 가족을 받지 못한 호출도 다른 가족으로 보고 거절한다.
 * 조회, 삭제, 종료는 화면의 가족을 받지 않으므로 `getSelectedFamilyUuid()` 를 쓴다.
 */
export async function requireScreenFamily(
  screenFamilyUuid: string
): Promise<string> {
  const familyUuid = await getSelectedFamilyUuid();
  if (!familyUuid) {
    throw ActionError.familyNotSelected();
  }
  if (screenFamilyUuid !== familyUuid) {
    revalidatePath("/", "layout");
    throw new ActionError(ErrorCode.NOT_FAMILY_MEMBER, FAMILY_CHANGED_MESSAGE);
  }
  return familyUuid;
}
