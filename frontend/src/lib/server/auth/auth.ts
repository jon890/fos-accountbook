import NextAuth from "next-auth";
import { saveBackendTokenCookies } from "./backend-token-cookies";
import { authConfig, withBackendTokenRefresh } from "./config";

/**
 * Auth.js v5 exports
 * - handlers: API 라우트 핸들러 (GET, POST)
 * - auth: Server Component에서 세션 가져오기
 * - signIn: 로그인 함수
 * - signOut: 로그아웃 함수
 */
export const { auth, signIn, signOut } = NextAuth(authConfig);
export const { handlers } = NextAuth(withBackendTokenRefresh(saveBackendTokenCookies));
