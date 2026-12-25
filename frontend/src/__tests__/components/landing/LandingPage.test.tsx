import { LandingPage } from "@/components/landing/LandingPage";
import { render, screen } from "@testing-library/react";

describe("LandingPage", () => {
  it("위와 아래에 서비스 이름을 보이고 저장소 이름은 보이지 않는다", () => {
    const { container } = render(<LandingPage />);

    expect(screen.getByText("우리집 가계부")).toBeInTheDocument();
    expect(screen.getByText(/^© \d{4} 우리집 가계부$/)).toBeInTheDocument();
    expect(container).not.toHaveTextContent("fos-accountbook");
  });
});
