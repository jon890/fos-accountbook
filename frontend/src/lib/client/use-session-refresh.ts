"use client";

import { getSession, useSession } from "next-auth/react";
import { useCallback, useEffect, useRef } from "react";

const READY_CHECK_INTERVAL_MS = 100;
const MAX_READY_CHECKS = 50;
const MAX_UPDATES = 3;

/**
 * 세션 갱신 훅
 *
 * 기본 가족을 바꾼 뒤 세션에 담긴 프로필을 새로 받는다.
 * 서버는 전용 쿠키에 고른 가족으로 저장하고 조회한다. 액션이 성공하면 선택은 이미 바뀌었으므로, 갱신이 실패해도 이전 가족으로 되돌려 보이지 않는다 (ADR-F03).
 *
 * @example
 * ```tsx
 * const { refreshSession } = useSessionRefresh();
 *
 * const result = await selectFamilyAction(familyUuid);
 * if (!result.success) {
 *   // 전환 실패를 알리고 이전 가족을 그대로 보인다
 *   return;
 * }
 * await refreshSession(familyUuid).catch(() => false);
 * // 갱신이 실패해도 화면을 새 가족으로 다시 받는다
 * ```
 */
export function useSessionRefresh() {
  const session = useSession();
  const latestSession = useRef(session);
  useEffect(() => {
    latestSession.current = session;
  });

  /** 세션의 기본 가족이 familyUuid 로 바뀌었으면 true 를 돌려준다. */
  const refreshSession = useCallback(async (familyUuid: string): Promise<boolean> => {
    const updateProfile = async () => {
      // 세션을 읽는 중에 부른 update() 는 아무 일도 하지 않고 끝난다
      for (let i = 0; i < MAX_READY_CHECKS && latestSession.current.status === "loading"; i += 1) {
        await new Promise((resolve) => setTimeout(resolve, READY_CHECK_INTERVAL_MS));
      }
      // 값을 넘겨야 jwt callback 이 trigger="update" 로 불려 프로필을 다시 조회한다. 인자가 없으면 세션을 읽기만 한다
      await latestSession.current.update({});
    };

    // 갱신해도 이전 가족으로 남을 수 있어 쿠키에 남은 세션을 다시 읽어 확인한다.
    // - 프로필 조회가 실패하면 서버는 이전 프로필을 유지한다
    // - 갱신 전에 떠난 요청(미리 받기 등)의 응답이 늦게 오면 옛 세션 쿠키로 덮는다
    for (let i = 0; i < MAX_UPDATES; i += 1) {
      await updateProfile();
      const stored = await getSession({ broadcast: false });
      if (stored?.user?.profile?.defaultFamilyUuid === familyUuid) return true;
    }
    return false;
  }, []);

  return { refreshSession };
}
