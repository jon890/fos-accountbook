/**
 * getInvitationInfoAction 테스트
 * @jest-environment node
 */

jest.mock("@/lib/env/server.env", () => ({
  serverEnv: {
    BACKEND_API_URL: "http://localhost:8080",
    AUTH_URL: "http://localhost:3000",
  },
}));
jest.mock("@/lib/server/auth/auth", () => ({
  handlers: {},
  auth: jest.fn(),
  signIn: jest.fn(),
  signOut: jest.fn(),
}));
jest.mock("@/services/invitation/invitation-service");

import { getInvitationInfoAction } from "@/actions/invitation/get-invitation-info-action";
import { getInvitationInfo } from "@/services/invitation/invitation-service";

const mockGetInvitationInfo = getInvitationInfo as jest.MockedFunction<
  typeof getInvitationInfo
>;

// 백엔드가 만드는 초대 토큰 형식(영문 대소문자와 숫자 32자)
const VALID_TOKEN = "aB3dE5gH7jK9mN1pQ3sT5vW7xY9zA1cD";

describe("getInvitationInfoAction", () => {
  beforeEach(() => {
    jest.clearAllMocks();
  });

  describe("잘못된 토큰 형식", () => {
    it.each([
      ["빈 문자열", ""],
      ["하이픈이 든 문자열", "not-a-token"],
      ["스크립트 주입 시도", "<script>alert(1)</script>"],
      ["짧은 문자열", "abc123"],
      ["32자 경로 이동 시도", "../../families/aaaaaaaaaaaaaaaaa"],
    ])("%s → 에러 반환, service 호출 없음", async (_, token) => {
      const result = await getInvitationInfoAction(token);

      expect(result.success).toBe(false);
      expect(mockGetInvitationInfo).not.toHaveBeenCalled();
    });
  });

  it("백엔드가 만든 토큰 → service 호출 후 successResult 반환", async () => {
    const mockData = {
      valid: true,
      familyName: "테스트 가족",
      expiresAt: new Date("2026-12-31"),
    };
    mockGetInvitationInfo.mockResolvedValue(mockData);

    const result = await getInvitationInfoAction(VALID_TOKEN);

    expect(result.success).toBe(true);
    if (result.success) {
      expect(result.data).toEqual(mockData);
    }
    expect(mockGetInvitationInfo).toHaveBeenCalledWith(VALID_TOKEN);
    expect(mockGetInvitationInfo).toHaveBeenCalledTimes(1);
  });

  it("service 에러 → 에러 ActionResult 반환", async () => {
    mockGetInvitationInfo.mockRejectedValue(new Error("서비스 오류"));

    const result = await getInvitationInfoAction(VALID_TOKEN);

    expect(result.success).toBe(false);
  });
});
