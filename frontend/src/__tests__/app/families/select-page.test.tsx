jest.mock("@/actions/family/get-families-action", () => ({ getFamiliesAction: jest.fn() }));
jest.mock("@/components/families/FamilySelectorPage", () => ({
  FamilySelectorPage: () => <div>가족 선택 화면</div>,
}));
jest.mock("next/navigation", () => ({
  redirect: jest.fn((url: string) => {
    throw new Error(`redirect:${url}`);
  }),
}));

import { getFamiliesAction } from "@/actions/family/get-families-action";
import FamilySelectPage from "@/app/(authenticated)/families/select/page";
import { render, screen } from "@testing-library/react";

const mockGetFamilies = jest.mocked(getFamiliesAction);

describe("가족 선택 페이지", () => {
  it("속한 가족이 없으면 가족 만들기로 보낸다", async () => {
    mockGetFamilies.mockResolvedValue({ success: true, data: [] });

    await expect(FamilySelectPage()).rejects.toThrow("redirect:/families/create");
  });

  it("가족 목록 조회가 실패하면 가족 만들기로 보내지 않고 다시 시도할 수 있는 화면을 보인다", async () => {
    mockGetFamilies.mockResolvedValue({
      success: false,
      error: { code: "C003", message: "서버 오류" },
    });

    render(await FamilySelectPage());

    expect(screen.getByText("가족 선택 화면")).toBeInTheDocument();
  });

  it("세션이 만료됐으면 가족 만들기 대신 로그인으로 보낸다", async () => {
    mockGetFamilies.mockResolvedValue({
      success: false,
      error: { code: "A002", message: "세션이 만료되었습니다" },
    });

    await expect(FamilySelectPage()).rejects.toThrow("redirect:/auth/signin?error=auth");
  });
});
