import type { NextAuthConfig } from "next-auth";
import Google from "next-auth/providers/google";
import Naver from "next-auth/providers/naver";
import { requestSocialLogin } from "./backend-auth";
import type { SaveBackendTokens } from "./backend-token-cookies";
import { fetchUserProfile } from "./profile-fetcher";
import { refreshTokenIfNeeded } from "./refresh-token";
import { clearSelectedFamily, readSelectedFamily } from "./selected-family-cookie";

export const authConfig = {
  providers: [Google, Naver],
  callbacks: {
    /**
     * 사용자의 가입 허용 여부 제어
     * https://authjs.dev/guides/restricting-user-access
     */
    // 모든 사용자 허용 — 접근 제어 추가 시 user, account, profile 파라미터 사용
    async signIn() {
      return true;
    },

    /**
     * auth.js JWT 토큰이 생성된 후에 호출되는 콜백
     * 이 시점에서, backend를 호출하여 backend 호출용 jwt 토큰을 발급받아 와야한다.
     *
     * 프로필 정보도 JWT 토큰에 캐싱하여 session callback에서 매번 API 호출하지 않도록 함.
     * - 초기 로그인 시: 프로필 조회 후 토큰에 저장
     * - trigger === "update" 시: 프로필 재조회 (클라이언트에서 update() 호출 시)
     */
    async jwt({ token, user, account, trigger }) {
      // 초기 로그인 시
      const firstJwtCreated = user && account;
      if (firstJwtCreated) {
        console.log(
          `[auth.js callback (JWT)] social login started - userId: ${user.id}`
        );
        const socialLoginResponse = await requestSocialLogin({
          provider: account.provider,
          providerId: account.providerAccountId,
          email: user.email,
          name: user.name,
          image: user.image,
        });

        // JWT 토큰에도 저장 (session 콜백에서 사용)
        token.userUuid = socialLoginResponse.user.uuid;
        token.backendAccessToken = socialLoginResponse.accessToken;
        token.backendRefreshToken = socialLoginResponse.refreshToken;
        token.backendTokenExpiredAt = socialLoginResponse.expiredAt;
        token.backendTokenIssuedAt = socialLoginResponse.issuedAt;

        // 프로필 정보 조회 후 토큰에 저장
        token.profile = await fetchUserProfile();
        await clearSelectedFamily();

        return token;
      }

      // 세션 업데이트 요청 시 (클라이언트에서 update() 호출)
      // 프로필이 변경되었을 수 있으므로 다시 조회
      if (trigger === "update") {
        console.log(
          "[auth.js callback (JWT)] session update - refetching profile"
        );
        // 조회가 일시적으로 실패해도 이전 프로필을 지우지 않는다. 지우면 선택한 가족이 세션에서 사라진다
        token.profile = (await fetchUserProfile()) ?? token.profile;
        return token;
      }

      return token;
    },

    /**
     * Session Object 생성 단계
     *
     * server component + server action 모두 auth()를 자주 호출하므로
     * session callback이 지속적으로 호출됨.
     * 따라서 외부 API 호출 없이 JWT 토큰에 캐싱된 프로필을 사용.
     *
     * 프로필 업데이트가 필요한 경우:
     * 1. Server Action에서 프로필 수정 후 update() 호출
     * 2. jwt callback(trigger="update")에서 프로필 재조회
     *
     * 선택한 가족은 토큰보다 전용 쿠키가 앞선다. 토큰은 늦게 온 응답이 이전 값으로 되돌릴 수 있다.
     */
    async session({ session, token }) {
      const profile = token.profile ?? null;
      const selectedFamilyUuid = await readSelectedFamily();
      return {
        ...session,
        user: {
          ...session.user,
          userUuid: token.userUuid,
          profile:
            profile && selectedFamilyUuid
              ? { ...profile, defaultFamilyUuid: selectedFamilyUuid }
              : profile,
        },
      };
    },
  },
  pages: {
    signIn: "/auth/signin",
    error: "/auth/error",
  },
  session: {
    strategy: "jwt",
    maxAge: 30 * 24 * 60 * 60, // 30 days
    updateAge: 24 * 60 * 60, // 1 day
  },
} satisfies NextAuthConfig;

/** 토큰은 갱신 결과를 응답 쿠키에 쓸 수 있는 요청에서만 갱신한다. */
export function withBackendTokenRefresh(saveTokens: SaveBackendTokens): NextAuthConfig {
  return {
    ...authConfig,
    callbacks: {
      ...authConfig.callbacks,
      async jwt(params) {
        const token = params.user && params.account
          ? params.token
          : await refreshTokenIfNeeded(params.token, saveTokens);
        return authConfig.callbacks.jwt({ ...params, token });
      },
    },
  };
}
