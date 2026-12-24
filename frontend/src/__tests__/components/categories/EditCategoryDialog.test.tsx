import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { EditCategoryDialog } from "@/app/(authenticated)/categories/_components/EditCategoryDialog";
import { updateCategoryAction } from "@/actions/category/update-category-action";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { toast } from "sonner";

jest.mock("@/hooks/useMediaQuery", () => ({
  useMediaQuery: jest.fn(),
}));

// Mock server action
jest.mock("@/actions/category/update-category-action", () => ({
  updateCategoryAction: jest.fn(),
}));

jest.mock("sonner", () => ({
  toast: {
    success: jest.fn(),
    error: jest.fn(),
  },
}));

const mockCategory = {
  uuid: "cat-1",
  familyUuid: "fam-1",
  type: "EXPENSE" as const,
  name: "Original Name",
  color: "#000000",
  icon: "🍔",
  excludeFromBudget: true, // Initially excluded
  createdAt: "2023-01-01",
  updatedAt: "2023-01-01",
};

describe("EditCategoryDialog", () => {
  const mockOnOpenChange = jest.fn();
  const mockOnSuccess = jest.fn();

  beforeEach(() => {
    jest.clearAllMocks();
    jest.mocked(useMediaQuery).mockReturnValue(true);
  });

  it.each([
    [false, "sheet-content"],
    [true, "dialog-content"],
  ])("폭에 따라 %s에서 %s를 표시하고 색 문자열을 숨긴다", (isDesktop, slot) => {
    jest.mocked(useMediaQuery).mockReturnValue(isDesktop);

    const { container } = render(
      <EditCategoryDialog
        open={true}
        onOpenChange={mockOnOpenChange}
        category={mockCategory}
        onSuccess={mockOnSuccess}
      />,
    );

    expect(container.ownerDocument.querySelector(`[data-slot="${slot}"]`)).toBeInTheDocument();
    expect(screen.queryByText(mockCategory.color)).not.toBeInTheDocument();
  });

  it("initializes form with category data including excludeFromBudget", () => {
    render(
      <EditCategoryDialog
        open={true}
        onOpenChange={mockOnOpenChange}
        category={mockCategory}
        onSuccess={mockOnSuccess}
      />
    );

    expect(screen.getByDisplayValue("Original Name")).toBeInTheDocument();
    expect(screen.getByLabelText("예산 합계에서 제외")).toBeChecked();
  });

  it("updates excludeFromBudget when checkbox is toggled", async () => {
    (updateCategoryAction as jest.Mock).mockResolvedValue({
      success: true,
      data: { ...mockCategory, excludeFromBudget: false },
    });

    render(
      <EditCategoryDialog
        open={true}
        onOpenChange={mockOnOpenChange}
        category={mockCategory}
        onSuccess={mockOnSuccess}
      />
    );

    const user = userEvent.setup();

    // Uncheck
    await user.click(screen.getByLabelText("예산 합계에서 제외"));
    await user.click(screen.getByRole("button", { name: "수정" }));

    await waitFor(() => {
      expect(updateCategoryAction).toHaveBeenCalledWith(
        mockCategory.uuid,
        expect.objectContaining({
          excludeFromBudget: false,
        }),
        mockCategory.familyUuid,
      );
    });
  });

  it("가족이 달라 거절되면 알리고 창을 닫는다", async () => {
    const message = "다른 곳에서 가족을 바꿔 저장하지 않았습니다";
    jest.mocked(updateCategoryAction).mockResolvedValue({ success: false, error: { code: "F003", message } });
    const user = userEvent.setup();
    render(
      <EditCategoryDialog
        open={true}
        onOpenChange={mockOnOpenChange}
        category={mockCategory}
        onSuccess={mockOnSuccess}
      />,
    );

    await user.click(screen.getByRole("button", { name: "수정" }));

    await waitFor(() => expect(mockOnOpenChange).toHaveBeenCalledWith(false));
    expect(toast.error).toHaveBeenCalledTimes(1);
    expect(toast.error).toHaveBeenCalledWith(message);
    expect(mockOnSuccess).not.toHaveBeenCalled();
  });
});
