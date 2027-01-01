/**
 * 선택한 가족을 세션 토큰과 나눠 두는 방식 테스트
 * @jest-environment node
 */

// jest.setup.js 가 설정 모듈을 가짜로 바꾸므로 실제 모듈로 되돌린다
jest.unmock("@/lib/server/auth/config");
jest.mock("next-auth/providers/google", () => ({ __esModule: true, default: {} }));
jest.mock("next-auth/providers/naver", () => ({ __esModule: true, default: {} }));
jest.mock("@/lib/env/server.env", () => ({ serverEnv: { NODE_ENV: "production" } }));
jest.mock("@/lib/server/auth/backend-auth", () => ({
  requestSocialLogin: jest.fn(),
  refreshBackendToken: jest.fn(),
}));
jest.mock("@/lib/server/auth/profile-fetcher", () => ({ fetchUserProfile: jest.fn() }));
jest.mock("next/headers", () => ({ cookies: jest.fn() }));

import { refreshBackendToken, requestSocialLogin } from "@/lib/server/auth/backend-auth";
import { authConfig, withBackendTokenRefresh } from "@/lib/server/auth/config";
import { fetchUserProfile } from "@/lib/server/auth/profile-fetcher";
import { saveSelectedFamily } from "@/lib/server/auth/selected-family-cookie";
import type { JWT } from "next-auth/jwt";
import { cookies } from "next/headers";

const FIRST_FAMILY = "11111111-1111-4111-8111-111111111111";
const SECOND_FAMILY = "11111111-1111-4111-8111-111111111112";
const COOKIE = "selected_family_uuid";
const profile = {
  timezone: "Asia/Seoul",
  language: "ko",
  currency: "KRW",
  defaultFamilyUuid: FIRST_FAMILY,
};

const store = { get: jest.fn(), set: jest.fn(), delete: jest.fn() };

function readSession(token: Partial<JWT>) {
  const params = { session: { user: {} }, token } as unknown as Parameters<
    typeof authConfig.callbacks.session
  >[0];
  return authConfig.callbacks.session(params);
}

function runJwt(params: object) {
  return authConfig.callbacks.jwt(
    params as unknown as Parameters<typeof authConfig.callbacks.jwt>[0],
  );
}

describe("선택한 가족", () => {
  beforeEach(() => {
    jest.clearAllMocks();
    store.get.mockReturnValue(undefined);
    jest.mocked(cookies).mockResolvedValue(store as never);
    jest.spyOn(console, "log").mockImplementation(() => {});
  });

  it("늦게 온 응답이 세션 토큰을 이전 가족으로 되돌려도 고른 가족을 쓴다", async () => {
    store.get.mockReturnValue({ value: SECOND_FAMILY });

    const session = await readSession({ profile } as Partial<JWT>);

    expect(store.get).toHaveBeenCalledWith(COOKIE);
    expect(session.user.profile).toEqual({ ...profile, defaultFamilyUuid: SECOND_FAMILY });
  });

  it("고른 적이 없으면 토큰의 기본 가족을 쓴다", async () => {
    const session = await readSession({ profile } as Partial<JWT>);

    expect(session.user.profile).toEqual(profile);
  });

  it("쿠키 값이 UUID 가 아니면 API 경로에 넣지 않고 토큰의 기본 가족을 쓴다", async () => {
    store.get.mockReturnValue({ value: "../users/me" });

    const session = await readSession({ profile } as Partial<JWT>);

    expect(session.user.profile).toEqual(profile);
  });

  it("프로필이 없으면 쿠키가 있어도 프로필을 만들지 않는다", async () => {
    store.get.mockReturnValue({ value: SECOND_FAMILY });

    const session = await readSession({ profile: null });

    expect(session.user.profile).toBeNull();
  });

  it("고른 가족은 스크립트가 읽지 못하는 쿠키에 저장한다", async () => {
    await saveSelectedFamily(SECOND_FAMILY);

    expect(store.set).toHaveBeenCalledWith(
      COOKIE,
      SECOND_FAMILY,
      expect.objectContaining({ httpOnly: true, secure: true, sameSite: "lax", path: "/" }),
    );
  });

  it("로그인하면 이전 사용자의 선택을 지운다", async () => {
    jest.mocked(requestSocialLogin).mockResolvedValue({ user: { uuid: "user-2" } } as never);
    jest.mocked(fetchUserProfile).mockResolvedValue(profile as never);

    await runJwt({ token: {}, user: { id: "user-2" }, account: { provider: "google" } });

    expect(store.delete).toHaveBeenCalledWith(COOKIE);
  });

  it("토큰을 갱신하거나 세션을 갱신하는 응답은 고른 가족을 건드리지 않는다", async () => {
    jest.mocked(refreshBackendToken).mockResolvedValue({
      success: true,
      data: {
        accessToken: "new",
        refreshToken: "new-refresh",
        expiredAt: "2099-01-01T00:00:00.000Z",
      },
    } as never);
    const expired = {
      profile,
      backendAccessToken: "old",
      backendRefreshToken: "refresh",
      backendTokenExpiredAt: "2020-01-01T00:00:00.000Z",
    };

    const jwt = withBackendTokenRefresh(jest.fn()).callbacks!.jwt!;
    const token = await jwt({ token: expired } as Parameters<typeof jwt>[0]);
    await jwt({ token, trigger: "update" } as Parameters<typeof jwt>[0]);

    expect(refreshBackendToken).toHaveBeenCalledTimes(1);
    expect(store.set).not.toHaveBeenCalled();
    expect(store.delete).not.toHaveBeenCalled();
  });

  it("서버 컴포넌트에서 세션을 읽을 때는 만료가 임박해도 토큰을 갱신하지 않는다", async () => {
    await runJwt({
      token: {
        backendAccessToken: "old",
        backendRefreshToken: "refresh",
        backendTokenExpiredAt: "2020-01-01T00:00:00.000Z",
      },
    });

    expect(refreshBackendToken).not.toHaveBeenCalled();
  });
});
