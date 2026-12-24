/**
 * 세션 갱신(trigger="update") 때 jwt callback 이 프로필을 다루는 방식 테스트
 * @jest-environment node
 */

// jest.setup.js 가 설정 모듈을 가짜로 바꾸므로 실제 모듈로 되돌린다
jest.unmock("@/lib/server/auth/config");
jest.mock("next-auth/providers/google", () => ({ __esModule: true, default: {} }));
jest.mock("next-auth/providers/naver", () => ({ __esModule: true, default: {} }));
jest.mock("@/lib/server/auth/backend-auth", () => ({ requestSocialLogin: jest.fn() }));
jest.mock("@/lib/server/auth/refresh-token", () => ({ refreshTokenIfNeeded: jest.fn() }));
jest.mock("@/lib/server/auth/profile-fetcher", () => ({ fetchUserProfile: jest.fn() }));
jest.mock("@/lib/server/auth/selected-family-cookie", () => ({}));

import { authConfig } from "@/lib/server/auth/config";
import { fetchUserProfile } from "@/lib/server/auth/profile-fetcher";
import type { JWT } from "next-auth/jwt";

const profile = {
  timezone: "Asia/Seoul",
  language: "ko",
  currency: "KRW",
  defaultFamilyUuid: "family-1",
};

function updateSession(token: JWT) {
  const params = { token, trigger: "update" } as unknown as Parameters<
    typeof authConfig.callbacks.jwt
  >[0];
  return authConfig.callbacks.jwt(params);
}

describe("세션 갱신", () => {
  beforeEach(() => {
    jest.spyOn(console, "log").mockImplementation(() => {});
  });

  afterEach(() => {
    jest.restoreAllMocks();
  });

  it("프로필을 다시 조회하지 못하면 이전 프로필을 유지해 선택한 가족이 사라지지 않는다", async () => {
    jest.mocked(fetchUserProfile).mockResolvedValue(null);

    const token = await updateSession({ profile } as JWT);

    expect(token.profile).toEqual(profile);
  });

  it("프로필을 다시 조회하면 새 프로필로 바꾼다", async () => {
    const updated = { ...profile, defaultFamilyUuid: "family-2" };
    jest.mocked(fetchUserProfile).mockResolvedValue(updated as never);

    const token = await updateSession({ profile } as JWT);

    expect(token.profile).toEqual(updated);
  });
});
