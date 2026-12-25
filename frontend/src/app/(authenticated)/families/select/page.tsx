/**
 * Family Select Page - Server Component
 * 가족 선택 페이지
 *
 * 역할:
 * - 사용자가 속한 가족 목록 표시
 * - 가족 선택 UI 제공
 * - 가족이 없으면 생성 페이지로 리다이렉트
 */

import { getFamiliesAction } from "@/actions/family/get-families-action";
import { FamilySelectorPage } from "@/components/families/FamilySelectorPage";
import { ErrorCode } from "@/lib/errors";
import { handleActionError } from "@/lib/server/action-result-handler";
import { redirect } from "next/navigation";

// 동적 렌더링 (최신 가족 목록)
export const dynamic = "force-dynamic";

export default async function FamilySelectPage() {
  // 1. 가족 목록 조회
  const familiesResult = await getFamiliesAction();

  // 2. 세션 만료는 로그인으로 보낸다 (docs/flow.md 「로그인 만료」)
  if (
    !familiesResult.success &&
    (familiesResult.error.code === ErrorCode.UNAUTHORIZED ||
      familiesResult.error.code === ErrorCode.SESSION_EXPIRED)
  ) {
    handleActionError(familiesResult);
  }

  // 3. 가족이 없으면 생성 페이지로. 조회 실패를 「가족 없음」으로 보면 이미 가족이 있는 사용자가 새로 만들게 된다
  if (familiesResult.success && familiesResult.data.length === 0) {
    redirect("/families/create");
  }

  // 4. 가족 선택 UI 렌더링. 조회 실패는 화면이 다시 불러오고, 또 실패하면 다시 시도 버튼을 보인다
  return <FamilySelectorPage />;
}
