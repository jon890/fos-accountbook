/**
 * jwt callback refresh 실패 가드 단위 테스트 (ADR-F09 jest.mock 방식)
 * @jest-environment node
 */

jest.mock("@/lib/env/server.env", () => ({
  serverEnv: {
    BACKEND_API_URL: "http://localhost:8080",
  },
}));

jest.mock("@/lib/server/auth/backend-auth");
jest.mock("next/headers", () => ({
  cookies: jest.fn().mockResolvedValue({ set: jest.fn() }),
}));

import { refreshBackendToken } from "@/lib/server/auth/backend-auth";
import { refreshTokenIfNeeded } from "@/lib/server/auth/refresh-token";
import type { JWT } from "next-auth/jwt";

const mockRefreshBackendToken = refreshBackendToken as jest.MockedFunction<
  typeof refreshBackendToken
>;
const saveTokens = jest.fn();

function makeToken(overrides: Partial<JWT> = {}): JWT {
  const futureExpiry = new Date(Date.now() + 3600000).toISOString();
  return {
    userUuid: "test-uuid",
    backendAccessToken: "access-token",
    backendRefreshToken: "refresh-token",
    backendTokenExpiredAt: futureExpiry,
    backendTokenIssuedAt: new Date().toISOString(),
    profile: null,
    ...overrides,
  };
}

function makeExpiredToken(overrides: Partial<JWT> = {}): JWT {
  const pastExpiry = new Date(Date.now() - 1000).toISOString();
  return makeToken({ backendTokenExpiredAt: pastExpiry, ...overrides });
}

describe("refreshTokenIfNeeded — refresh 실패 가드", () => {
  beforeEach(() => {
    mockRefreshBackendToken.mockReset();
  });

  it("백엔드가 갱신 토큰을 거절하면 다음 요청에서 다시 보내지 않는다", async () => {
    mockRefreshBackendToken.mockResolvedValue({
      success: false,
      rejected: true,
    });

    const token = makeExpiredToken();
    const result = await refreshTokenIfNeeded(token, saveTokens);
    await refreshTokenIfNeeded(result, saveTokens);

    expect(result.error).toBe("RefreshTokenRejected");
    expect(mockRefreshBackendToken).toHaveBeenCalledTimes(1);
  });

  it("이전 세션의 원인이 불분명한 실패 표시는 다음 요청에서 다시 확인한다", async () => {
    mockRefreshBackendToken.mockResolvedValue({ success: false, rejected: false });
    const token = makeExpiredToken({ error: "RefreshAccessTokenError" });
    await refreshTokenIfNeeded(token, saveTokens);

    expect(mockRefreshBackendToken).toHaveBeenCalledTimes(1);
  });

  it("refresh 성공 시 토큰을 갱신하고 token.error가 undefined로 초기화된다", async () => {
    mockRefreshBackendToken.mockResolvedValue({
      success: true,
      data: {
        user: { uuid: "test-uuid", email: "test@test.com", name: "테스트" },
        accessToken: "new-access-token",
        refreshToken: "new-refresh-token",
        expiredAt: new Date(Date.now() + 3600000).toISOString(),
        issuedAt: new Date().toISOString(),
      },
    });

    const token = makeExpiredToken({ error: undefined });
    const result = await refreshTokenIfNeeded(token, saveTokens);

    expect(result.backendAccessToken).toBe("new-access-token");
    expect(result.error).toBeUndefined();
    expect(mockRefreshBackendToken).toHaveBeenCalledTimes(1);
  });

  it("만료 임박하지 않은 토큰은 refresh를 시도하지 않는다", async () => {
    const token = makeToken();
    await refreshTokenIfNeeded(token, saveTokens);

    expect(mockRefreshBackendToken).not.toHaveBeenCalled();
  });
});
