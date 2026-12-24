/**
 * 가족이 정해진 뒤 화면을 새로 받게 하는 Server Action
 *
 * 헤더는 화면을 옮겨도 다시 그리지 않고, 브라우저는 옛 세션으로 미리 받은 화면을 들고 있다.
 * 그대로 달력으로 옮기면 「가족 없음」 때 받은 이동이 재생돼 가족 만들기로 되돌아간다.
 * 세션을 갱신한 뒤, 화면을 옮기기 전에 부른다.
 */

"use server";

import { handleActionError, successResult, type ActionResult } from "@/lib/errors";
import { requireAuth } from "@/lib/server/auth/auth-helpers";
import { revalidatePath } from "next/cache";

export async function refreshFamilyViewsAction(): Promise<ActionResult<void>> {
  try {
    await requireAuth();
    revalidatePath("/", "layout");
    return successResult(undefined);
  } catch (error) {
    return handleActionError(error, "화면을 새로 불러오지 못했습니다");
  }
}
