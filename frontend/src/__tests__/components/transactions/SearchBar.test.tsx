import { act, fireEvent, render, screen } from "@testing-library/react";
import { SearchBar } from "@/app/(authenticated)/transactions/_components/SearchBar";

const mockReplace = jest.fn();
let mockQuery = "tab=expenses";

jest.mock("next/navigation", () => ({
  useSearchParams: () => new URLSearchParams(mockQuery),
}));
jest.mock("@/lib/client/navigation", () => ({
  useAppRouter: () => ({ push: jest.fn(), replace: mockReplace }),
}));

describe("SearchBar", () => {
  beforeEach(() => {
    jest.useFakeTimers();
    mockReplace.mockClear();
    mockQuery = "tab=expenses";
  });

  afterEach(() => {
    jest.useRealTimers();
  });

  function type(value: string) {
    fireEvent.change(screen.getByRole("textbox", { name: "거래 내역 검색" }), {
      target: { value },
    });
  }

  it("입력 직후 내역 화면을 떠나면 다시 내역 화면으로 끌고 오지 않는다", () => {
    const view = render(<SearchBar />);
    type("점심");

    view.unmount();
    act(() => {
      jest.advanceTimersByTime(300);
    });

    expect(mockReplace).not.toHaveBeenCalled();
  });

  it("입력 직후 탭을 바꾸면 바꾼 탭을 유지한 채 검색한다", () => {
    const view = render(<SearchBar />);
    type("월급");

    mockQuery = "tab=incomes";
    view.rerender(<SearchBar />);
    act(() => {
      jest.advanceTimersByTime(300);
    });

    expect(mockReplace).toHaveBeenCalledTimes(1);
    const url = new URL(mockReplace.mock.calls[0][0], "http://localhost");
    expect(url.searchParams.get("tab")).toBe("incomes");
    expect(url.searchParams.get("q")).toBe("월급");
  });
});
