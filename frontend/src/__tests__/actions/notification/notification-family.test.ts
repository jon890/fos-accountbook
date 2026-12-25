/**
 * 알림의 가족이 지금 고른 가족과 다를 때 알림을 열지 않는지 확인한다 (ADR-F44)
 * @jest-environment node
 */

jest.mock("@/lib/env/server.env", () => ({
  serverEnv: { BACKEND_API_URL: "http://localhost:8080" },
}));
jest.mock("@/lib/server/auth/auth", () => ({
  handlers: {},
  auth: jest.fn(),
  signIn: jest.fn(),
  signOut: jest.fn(),
}));
jest.mock("@/lib/server/auth/auth-helpers");
jest.mock("@/services/notification/notification-service");
jest.mock("next/cache", () => ({ revalidatePath: jest.fn() }));

import { checkNotificationFamilyAction } from "@/actions/notification/check-notification-family-action";
import { markNotificationReadAction } from "@/actions/notification/mark-notification-read-action";
import { ActionError } from "@/lib/errors";
import { getSelectedFamilyUuid, requireAuth } from "@/lib/server/auth/auth-helpers";
import { markNotificationRead } from "@/services/notification/notification-service";
import { revalidatePath } from "next/cache";

const FAMILY = "family-1";
const NOTIFICATION = "3f2b8c1e-6d4a-4b7e-9c2f-1a5d8e7b6c40";
const NOTICE = "다른 곳에서 가족을 바꿔 알림을 열지 않았습니다. 지금 가족의 화면을 확인해 주세요.";

const actions = [
  ["읽지 않은 알림", () => markNotificationReadAction(FAMILY, NOTIFICATION)],
  ["이미 읽은 알림", () => checkNotificationFamilyAction(FAMILY)],
] as const;

beforeEach(() => {
  jest.resetAllMocks();
  jest.mocked(getSelectedFamilyUuid).mockResolvedValue(FAMILY);
});

describe.each(actions)("%s을 누르면", (_name, open) => {
  it("고른 가족이 다를 때 읽음으로 바꾸지 않고, 알릴 문구와 지금 가족의 화면을 돌려준다", async () => {
    jest.mocked(getSelectedFamilyUuid).mockResolvedValue("family-2");

    expect(await open()).toMatchObject({ success: false, error: { code: "F003", message: NOTICE } });
    expect(markNotificationRead).not.toHaveBeenCalled();
    expect(revalidatePath).toHaveBeenCalledWith("/", "layout");
  });

  it("고른 가족이 같으면 성공한다", async () => {
    expect(await open()).toMatchObject({ success: true });
  });

  it("고른 가족이 없으면 가족이 다르다고 하지 않고 F002 를 돌려준다", async () => {
    jest.mocked(getSelectedFamilyUuid).mockResolvedValue(null);

    expect(await open()).toMatchObject({ success: false, error: { code: "F002" } });
    expect(markNotificationRead).not.toHaveBeenCalled();
  });

  it("로그인하지 않았으면 가족을 대조하지 않고 A001 을 돌려준다", async () => {
    jest.mocked(requireAuth).mockRejectedValue(ActionError.unauthorized());

    expect(await open()).toMatchObject({ success: false, error: { code: "A001" } });
    expect(getSelectedFamilyUuid).not.toHaveBeenCalled();
    expect(markNotificationRead).not.toHaveBeenCalled();
  });
});

it("이미 읽은 알림의 가족 확인은 화면을 다시 그리지 않는다", async () => {
  await checkNotificationFamilyAction(FAMILY);

  expect(revalidatePath).not.toHaveBeenCalled();
});
