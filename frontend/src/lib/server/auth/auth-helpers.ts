/**
 * 인증 관련 헬퍼 함수
 * Server Actions에서 공통으로 사용되는 인증 로직
 */

import { ActionError } from "@/lib/errors";
import { getCachedSession } from "@/lib/server/cache";
import { getFamilies } from "@/services/family/family-service";
import type { Session } from "next-auth";

/**
 * 인증 확인 및 세션 반환
 * 인증되지 않은 경우 ActionError를 throw
 *
 * Action 은 redirect() 를 부르지 않는다. redirect() 는 예외를 던지므로 Action 의 catch 가 삼켜
 * 내부 문구가 사용자에게 보이고, 시트에 적던 입력도 사라진다. 이동은 Page 와 proxy.ts 가 맡는다.
 *
 * @returns 현재 세션
 * @throws ActionError.unauthorized() - 인증되지 않은 경우
 *
 * @example
 * ```typescript
 * export async function myAction() {
 *   const session = await requireAuth();
 *   // session.user.id를 사용할 수 있음
 * }
 * ```
 */
export async function requireAuth(): Promise<Session> {
  const session = await getCachedSession();

  if (!session?.user?.userUuid) {
    throw ActionError.unauthorized();
  }

  return session;
}

/**
 * 선택된 가족 UUID 가져오기
 * 세션의 profile.defaultFamilyUuid를 반환 (session callback 이 전용 쿠키의 선택을 먼저 쓴다)
 *
 * @returns 선택된 가족 UUID 또는 null
 */
export async function getSelectedFamilyUuid(): Promise<string | null> {
  const session = await getCachedSession();
  return session?.user?.profile?.defaultFamilyUuid ?? null;
}

/**
 * Multi-family 패턴 권한 검증 (가족 권한 확인 패턴 B, docs/code-architecture.md).
 * 사용자가 해당 family 의 member 인지 확인. 미소속 시 entityNotFound throw.
 *
 * Single-family Action 은 `getSelectedFamilyUuid()` 비교로 충분 — 본 helper 는
 * settings 처럼 본인 속한 여러 가족 중 하나를 다루는 Action 전용.
 *
 * 주의: `getFamilies()` 는 매 호출마다 백엔드 페치 (request 단위 캐시 미적용).
 * 동일 request 안에서 다른 곳이 getFamilies 를 또 부르면 중복 왕복 발생 — 빈도
 * 낮은 Action 권한 검증 용도라 현재는 React cache() 미사용. 호출 빈도가
 * 높아지면 family-service 측에 cache() 도입 검토.
 */
export async function assertFamilyAccess(familyUuid: string): Promise<void> {
  const families = await getFamilies();
  if (!families.some((f) => f.uuid === familyUuid)) {
    throw ActionError.entityNotFound("가족", familyUuid);
  }
}
