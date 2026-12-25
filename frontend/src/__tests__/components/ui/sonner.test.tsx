import { Toaster } from "@/components/ui/sonner";
import { render } from "@testing-library/react";
import { useTheme } from "next-themes";

const mockedSonner = jest.fn<null, [unknown]>(() => null);

jest.mock("next-themes", () => ({
  useTheme: jest.fn(),
}));

jest.mock("sonner", () => ({
  Toaster: (props: unknown) => mockedSonner(props),
}));

const mockedUseTheme = useTheme as jest.MockedFunction<typeof useTheme>;

describe("Toaster", () => {
  beforeEach(() => {
    mockedSonner.mockClear();
    mockedUseTheme.mockReturnValue({
      theme: "light",
      resolvedTheme: "light",
      setTheme: jest.fn(),
      themes: ["light", "dark", "system"],
      systemTheme: "light",
      forcedTheme: undefined,
    });
  });

  it("system 선택 시 실제 적용된 다크 테마를 Sonner에 전달한다", () => {
    mockedUseTheme.mockReturnValue({
      theme: "system",
      resolvedTheme: "dark",
      setTheme: jest.fn(),
      themes: ["light", "dark", "system"],
      systemTheme: "dark",
      forcedTheme: undefined,
    });

    render(<Toaster />);

    expect(mockedSonner).toHaveBeenCalledWith(
      expect.objectContaining({ theme: "dark" }),
    );
  });

  it("style 을 받아도 바탕, 글자, 테두리 토큰을 유지한다", () => {
    render(<Toaster style={{ zIndex: 100 }} />);

    expect(mockedSonner).toHaveBeenCalledWith(
      expect.objectContaining({
        style: {
          "--normal-bg": "var(--color-bg-elev)",
          "--normal-text": "var(--color-fg)",
          "--normal-border": "var(--color-border)",
          zIndex: 100,
        },
      }),
    );
  });

  it("toastOptions 를 받아도 종류별 테두리 토큰을 함께 전달한다", () => {
    render(
      <Toaster
        toastOptions={{ classNames: { title: "font-medium" }, style: { zIndex: 100 } }}
      />,
    );

    expect(mockedSonner).toHaveBeenCalledWith(
      expect.objectContaining({
        toastOptions: {
          classNames: {
            success: "[--normal-border:var(--color-brand-500)]",
            error: "[--normal-border:var(--color-expense)]",
            warning: "[--normal-border:var(--color-warning)]",
            info: "[--normal-border:var(--color-brand-400)]",
            title: "font-medium",
          },
          style: { zIndex: 100 },
        },
      }),
    );
  });

  it("sonner 의 기본 종류 색을 켜지 않는다", () => {
    render(<Toaster />);

    expect(mockedSonner).not.toHaveBeenCalledWith(
      expect.objectContaining({ richColors: true }),
    );
  });
});
