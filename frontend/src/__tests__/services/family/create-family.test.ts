/**
 * createFamily 서비스 테스트
 * @jest-environment node
 */

jest.mock("@/lib/server/api/client", () => ({
  serverApiGet: jest.fn(),
  serverApiPost: jest.fn(),
  serverApiPut: jest.fn(),
}));

import { serverApiPost, serverApiPut } from "@/lib/server/api/client";
import { createFamily } from "@/services/family/family-service";

const created = { uuid: "family-1", name: "우리 가족" };

describe("createFamily", () => {
  beforeEach(() => {
    jest.clearAllMocks();
    jest.mocked(serverApiPost).mockResolvedValue(created);
  });

  it("가족을 만든 뒤 기본 가족으로 지정한다", async () => {
    jest.mocked(serverApiPut).mockResolvedValue(undefined);

    await expect(createFamily({ name: "우리 가족" })).resolves.toEqual(created);
    expect(serverApiPut).toHaveBeenCalledWith("/users/me/profile", { defaultFamilyUuid: "family-1" });
  });

  it("기본 가족 지정만 실패하면 이미 만든 가족을 생성 실패로 알리지 않는다", async () => {
    jest.mocked(serverApiPut).mockRejectedValue(new Error("일시 오류"));

    await expect(createFamily({ name: "우리 가족" })).resolves.toEqual(created);
  });

  it("가족 생성이 실패하면 실패로 알리고 기본 가족을 바꾸지 않는다", async () => {
    jest.mocked(serverApiPost).mockRejectedValue(new Error("생성 오류"));

    await expect(createFamily({ name: "우리 가족" })).rejects.toThrow("생성 오류");
    expect(serverApiPut).not.toHaveBeenCalled();
  });
});
