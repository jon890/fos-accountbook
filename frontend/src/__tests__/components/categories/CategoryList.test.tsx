import { render, screen, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { CategoryList } from "@/app/(authenticated)/categories/_components/CategoryList";
import { CategoryResponse } from "@/types/category";

jest.mock("@/actions/category/delete-category-action", () => ({
  deleteCategoryAction: jest.fn(),
}));

jest.mock("sonner", () => ({
  toast: {
    success: jest.fn(),
    error: jest.fn(),
  },
}));

const categories: CategoryResponse[] = [
  {
    uuid: "cat-1",
    familyUuid: "fam-1",
    type: "EXPENSE",
    name: "Regular Category",
    color: "#000000",
    icon: "🍔",
    excludeFromBudget: false,
    createdAt: "",
    updatedAt: "",
  },
  {
    uuid: "cat-2",
    familyUuid: "fam-1",
    type: "EXPENSE",
    name: "Excluded Category",
    color: "#ffffff",
    icon: "🚫",
    excludeFromBudget: true,
    createdAt: "",
    updatedAt: "",
  },
];

describe("CategoryList", () => {
  it("아이콘과 이름 영역은 한 수정 버튼이고 별도 삭제 버튼은 수정 동작을 부르지 않는다", async () => {
    const onEdit = jest.fn();
    const user = userEvent.setup();
    render(<CategoryList categories={categories} onEdit={onEdit} onDelete={jest.fn()} />);
    await user.click(screen.getByText("🍔"));
    expect(onEdit).toHaveBeenCalledWith(categories[0]);
    screen.getByRole("button", { name: /Regular Category.*예산 포함/ }).focus();
    await user.keyboard("{Enter}");
    expect(onEdit).toHaveBeenCalledTimes(2);
    await user.click(screen.getByRole("button", { name: "Regular Category 삭제" }));
    expect(screen.getByRole("alertdialog")).toBeVisible();
    expect(onEdit).toHaveBeenCalledTimes(2);
  });
  it("displays badge for categories excluded from budget", () => {
    render(
      <CategoryList
        categories={categories}
        onEdit={jest.fn()}
        onDelete={jest.fn()}
      />
    );

    // Find the card for Excluded Category
    // We can find the heading first, then check its parent/container for the badge
    const excludedCategoryHeading = screen.getByRole("button", { name: /Excluded Category.*예산 제외/ });
    const excludedCardContent = excludedCategoryHeading.closest("li");
    
    // Check if badge is within the same container
    expect(within(excludedCardContent!).getByText("예산 제외")).toBeInTheDocument();

    // Find the card for Regular Category
    const regularCategoryHeading = screen.getByRole("button", { name: /Regular Category.*예산 포함/ });
    const regularCardContent = regularCategoryHeading.closest("li");

    // Check that badge is NOT within this container
    expect(within(regularCardContent!).queryByText("예산 제외")).not.toBeInTheDocument();
  });
});
