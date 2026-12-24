/**
 * 초대 버튼을 본 뒤 권한이 없어져 백엔드가 거절했을 때의 문구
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
jest.mock("@/lib/server/auth/auth-helpers", () => ({
  requireAuth: jest.fn(),
  getSelectedFamilyUuid: jest.fn().mockResolvedValue("family-1"),
}));
jest.mock("@/lib/server/api/client");
jest.mock("next/cache");

import { createInvitationLinkAction } from "@/actions/invitation/create-invitation-link-action";
import { deleteInvitationAction } from "@/actions/invitation/delete-invitation-action";
import { getActiveInvitationsAction } from "@/actions/invitation/get-active-invitations-action";
import {
  serverApiDelete,
  serverApiGet,
  serverApiPost,
} from "@/lib/server/api/client";
import { ServerApiError } from "@/lib/server/api/types";

const OWNER_ONLY = "가족을 만든 사람만 초대 링크를 만들고 관리할 수 있습니다";
const INVITATION_UUID = "550e8400-e29b-41d4-a716-446655440000";

function rejectWith(status: number, code: string) {
  const error = new ServerApiError("거절", status, { code, message: "거절" });
  jest.mocked(serverApiGet).mockRejectedValue(error);
  jest.mocked(serverApiPost).mockRejectedValue(error);
}

const actions = [
  ["생성", () => createInvitationLinkAction("family-1")],
  ["목록 조회", () => getActiveInvitationsAction("family-1")],
  ["삭제", () => deleteInvitationAction(INVITATION_UUID)],
] as const;

it.each(actions)("%s: 가족을 만든 사람이 아니면 이유를 알려 준다", async (_, action) => {
  rejectWith(403, "A005");
  expect(await action()).toMatchObject({
    success: false,
    error: { message: OWNER_ONLY, parameters: { backendCode: "A005" } },
  });
  expect(serverApiDelete).not.toHaveBeenCalled();
});

it.each(actions)("%s: 구성원이 아니게 됐으면 F003 으로 알려 준다", async (_, action) => {
  rejectWith(403, "F003");
  expect(await action()).toMatchObject({
    success: false,
    error: { code: "F003", message: "해당 가족의 구성원이 아닙니다" },
  });
});

it("권한과 무관한 실패는 기본 문구를 쓴다", async () => {
  rejectWith(500, "C006");
  expect(await createInvitationLinkAction("family-1")).toMatchObject({
    success: false,
    error: { code: "C003", message: "초대 링크 생성에 실패했습니다" },
  });
});
