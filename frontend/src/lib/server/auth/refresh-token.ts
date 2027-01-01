import type { JWT } from "next-auth/jwt";
import { refreshBackendToken } from "./backend-auth";
import type { SaveBackendTokens } from "./backend-token-cookies";

/**
 * refresh 실패 가드를 포함한 토큰 갱신 로직
 *
 * 만료 5분 전부터 갱신한다. 거절된 토큰은 다시 보내지 않고
 * 일시적인 실패 뒤에는 다음 요청에서 다시 시도한다.
 */
export async function refreshTokenIfNeeded(
  token: JWT,
  saveTokens: SaveBackendTokens
): Promise<JWT> {
  if (token.error === "RefreshTokenRejected") {
    return token;
  }

  if (
    token.backendTokenExpiredAt &&
    token.backendRefreshToken &&
    token.backendAccessToken
  ) {
    const expiredAt = new Date(token.backendTokenExpiredAt);
    const now = new Date();
    const bufferTime = 5 * 60 * 1000; // 5분 전에 갱신

    if (now.getTime() >= expiredAt.getTime() - bufferTime) {
      const refreshedResponse = await refreshBackendToken(
        { refreshToken: token.backendRefreshToken },
        saveTokens
      );

      if (refreshedResponse.success) {
        token.backendAccessToken = refreshedResponse.data.accessToken;
        token.backendRefreshToken = refreshedResponse.data.refreshToken;
        token.backendTokenExpiredAt = refreshedResponse.data.expiredAt;
        token.backendTokenIssuedAt = refreshedResponse.data.issuedAt;
        delete token.error;
      } else if (refreshedResponse.rejected) {
        // 보호 API 호출에서 401을 받으면 기존 로그인 만료 흐름으로 보낸다.
        token.error = "RefreshTokenRejected";
      }
    }
  }

  return token;
}
