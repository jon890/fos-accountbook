/**
 * 가족을 고르는 액션이 고른 가족을 쿠키에 저장하는지 테스트
 * @jest-environment node
 */

jest.mock("@/lib/server/auth/auth-helpers", () => ({
  requireAuth: jest.fn().mockResolvedValue({ user: { userUuid: "user-1" } }),
}));
jest.mock("@/lib/server/auth/selected-family-cookie", () => ({ saveSelectedFamily: jest.fn() }));
jest.mock("@/services/family/family-service", () => ({
  selectFamily: jest.fn(),
  createFamily: jest.fn(),
}));
jest.mock("@/services/user/user-service", () => ({ setDefaultFamily: jest.fn() }));
jest.mock("next/cache", () => ({ revalidatePath: jest.fn() }));

import { createFamilyAction } from "@/actions/family/create-family-action";
import { selectFamilyAction } from "@/actions/family/select-family-action";
import { setDefaultFamilyAction } from "@/actions/user/set-default-family-action";
import { requireAuth } from "@/lib/server/auth/auth-helpers";
import { saveSelectedFamily } from "@/lib/server/auth/selected-family-cookie";
import { createFamily, selectFamily } from "@/services/family/family-service";
import { setDefaultFamily } from "@/services/user/user-service";

const FAMILY = "11111111-1111-4111-8111-111111111112";

const cases = [
  { name: "가족 전환", backend: selectFamily, run: () => selectFamilyAction(FAMILY) },
  { name: "기본 가족 설정", backend: setDefaultFamily, run: () => setDefaultFamilyAction(FAMILY) },
  { name: "가족 만들기", backend: createFamily, run: () => createFamilyAction({ name: "본가" }) },
];

describe.each(cases)("$name", ({ backend, run }) => {
  beforeEach(() => {
    jest.clearAllMocks();
    jest.spyOn(console, "error").mockImplementation(() => {});
  });

  it("백엔드가 받아들이면 그 가족을 저장한다", async () => {
    jest.mocked(backend as jest.Mock).mockResolvedValue({ uuid: FAMILY });

    expect((await run()).success).toBe(true);
    expect(saveSelectedFamily).toHaveBeenCalledWith(FAMILY);
  });

  it("백엔드가 거절하면 저장하지 않는다", async () => {
    jest.mocked(backend as jest.Mock).mockRejectedValue(new Error("거절"));

    expect((await run()).success).toBe(false);
    expect(saveSelectedFamily).not.toHaveBeenCalled();
  });
});

it("이미 고른 가족이 있으면 가족을 더 만들어도 선택을 바꾸지 않는다", async () => {
  jest.clearAllMocks();
  jest.mocked(requireAuth as jest.Mock).mockResolvedValueOnce({
    user: { userUuid: "user-1", profile: { defaultFamilyUuid: "11111111-1111-4111-8111-111111111111" } },
  });
  jest.mocked(createFamily as jest.Mock).mockResolvedValue({ uuid: FAMILY });

  expect((await createFamilyAction({ name: "본가" })).success).toBe(true);
  expect(saveSelectedFamily).not.toHaveBeenCalled();
});
