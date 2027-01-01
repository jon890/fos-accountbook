/**
 * Auth.js v5 타입 확장
 *
 * Auth.js v5에서는 타입 확장 방식이 개선되었습니다.
 * declare module을 사용하여 기본 타입을 확장합니다.
 */

import { DefaultSession } from "next-auth";
import "next-auth/jwt";
import { UserProfile } from "./auth";

declare module "next-auth" {
  /**
   * Session 타입 확장
   *
   * id: 사용자 UUID (백엔드 User 테이블의 uuid 컬럼)
   * profile: 사용자 프로필 정보 (시간대, 언어, 통화 등)
   */
  interface Session {
    user: {
      userUuid: string;
      profile?: UserProfile;
    } & DefaultSession["user"];
  }
}

declare module "next-auth/jwt" {
  interface JWT {
    userUuid: string;
    backendAccessToken: string;
    backendRefreshToken: string;
    backendTokenExpiredAt: string;
    backendTokenIssuedAt: string;
    /** 사용자 프로필 정보 (jwt callback에서 캐싱) */
    profile: UserProfile | null;
    /** 이전 세션의 오류 값은 원인을 구분하지 않았으므로 다음 요청에서 다시 확인한다. */
    error?: "RefreshAccessTokenError" | "RefreshTokenRejected";
  }
}
