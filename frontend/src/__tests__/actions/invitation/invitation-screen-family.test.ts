/**
 * 초대 링크 생성과 목록 조회가 화면의 가족을 대조하는지 확인한다 (ADR-F44)
 * @jest-environment node
 */

jest.mock("@/lib/server/auth/auth-helpers", () => ({
  requireAuth: jest.fn(),
  getSelectedFamilyUuid: jest.fn(),
}));
jest.mock("@/services/invitation/invitation-service", () => ({
  createInvitationLink: jest.fn(),
  getActiveInvitations: jest.fn(),
}));
jest.mock("next/cache", () => ({ revalidatePath: jest.fn() }));

import { createInvitationLinkAction } from "@/actions/invitation/create-invitation-link-action";
import { getActiveInvitationsAction } from "@/actions/invitation/get-active-invitations-action";
import { getSelectedFamilyUuid } from "@/lib/server/auth/auth-helpers";
import { FAMILY_CHANGED_MESSAGE } from "@/lib/server/auth/screen-family";
import {
  createInvitationLink,
  getActiveInvitations,
} from "@/services/invitation/invitation-service";

const actions = [
  ["생성", createInvitationLinkAction, createInvitationLink],
  ["목록 조회", getActiveInvitationsAction, getActiveInvitations],
] as const;

beforeEach(() => {
  jest.clearAllMocks();
  jest.mocked(getSelectedFamilyUuid).mockResolvedValue("family-1");
});

it.each(actions)("%s: 화면의 가족이 고른 가족이면 그 가족으로 요청한다", async (_, action, service) => {
  expect(await action("family-1")).toMatchObject({ success: true });
  expect(service).toHaveBeenCalledWith("family-1");
});

it.each(actions)("%s: 화면의 가족이 고른 가족과 다르면 요청하지 않는다", async (_, action, service) => {
  expect(await action("family-2")).toMatchObject({
    success: false,
    error: { code: "F003", message: FAMILY_CHANGED_MESSAGE },
  });
  expect(service).not.toHaveBeenCalled();
});

it.each(actions)("%s: 고른 가족이 없으면 F002 로 거절한다", async (_, action, service) => {
  jest.mocked(getSelectedFamilyUuid).mockResolvedValue(null);
  expect(await action("family-1")).toMatchObject({ success: false, error: { code: "F002" } });
  expect(service).not.toHaveBeenCalled();
});
