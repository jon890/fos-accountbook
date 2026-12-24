/** @jest-environment node */

jest.mock("@/lib/server/auth/auth-helpers", () => ({ getSelectedFamilyUuid: jest.fn() }));
jest.mock("next/cache", () => ({ revalidatePath: jest.fn() }));

import { getSelectedFamilyUuid } from "@/lib/server/auth/auth-helpers";
import { FAMILY_CHANGED_MESSAGE, requireScreenFamily } from "@/lib/server/auth/screen-family";
import { revalidatePath } from "next/cache";

describe("requireScreenFamily", () => {
  beforeEach(() => {
    jest.clearAllMocks();
    jest.mocked(getSelectedFamilyUuid).mockResolvedValue("family-1");
  });

  it("화면의 가족이 지금 고른 가족이면 그 가족을 돌려준다", async () => {
    await expect(requireScreenFamily("family-1")).resolves.toBe("family-1");
    expect(revalidatePath).not.toHaveBeenCalled();
  });

  it.each(["family-2", ""])("화면의 가족이 '%s' 이면 거절하고 화면을 다시 그리게 한다", async (screenFamily) => {
    await expect(requireScreenFamily(screenFamily)).rejects.toMatchObject({
      code: "F003",
      message: FAMILY_CHANGED_MESSAGE,
    });
    expect(revalidatePath).toHaveBeenCalledWith("/", "layout");
  });

  it("가족을 받지 못한 호출도 거절한다", async () => {
    // 액션의 인자는 브라우저가 보낸 값이라 타입과 다를 수 있다
    const missing = undefined as unknown as string;
    await expect(requireScreenFamily(missing)).rejects.toMatchObject({ code: "F003" });
  });

  it("고른 가족이 없으면 F002 로 거절한다", async () => {
    jest.mocked(getSelectedFamilyUuid).mockResolvedValue(null);
    await expect(requireScreenFamily("family-1")).rejects.toMatchObject({ code: "F002" });
    expect(revalidatePath).not.toHaveBeenCalled();
  });
});
