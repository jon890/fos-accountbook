import { CategoryPageClient } from "./_components/CategoryPageClient";
import { getSelectedFamilyAction } from "@/actions/family/get-selected-family-action";
import { getFamilyCategoriesAction } from "@/actions/category/get-categories-action";
import { getFamiliesAction } from "@/actions/family/get-families-action";
import { CategoriesHero } from "@/components/categories/CategoriesHero";
import type { CategoryResponse } from "@/types/category";
import { redirect } from "next/navigation";

export default async function CategoriesPage() {
  const familyResult = await getSelectedFamilyAction();
  if (!familyResult.success || !familyResult.data) {
    redirect("/families/create");
  }
  const familyUuid = familyResult.data;

  const [categoriesResult, familiesResult] = await Promise.all([
    getFamilyCategoriesAction(familyUuid),
    getFamiliesAction(),
  ]);

  const categories: CategoryResponse[] = categoriesResult.success
    ? categoriesResult.data
    : [];
  const hasError = !categoriesResult.success;

  const familyInfo = familiesResult.success
    ? familiesResult.data.find((f) => f.uuid === familyUuid)
    : null;

  return (
    <div className="mx-auto max-w-4xl space-y-4 md:space-y-6 md:px-4 md:py-6">
      <CategoriesHero
        familyName={familyInfo?.name ?? null}
        categoryCount={categories.length}
      />

      <CategoryPageClient
        // 화면이 처음 받은 값을 state 로 들고 있다. 가족이 바뀌면 새로 만들어 이전 가족의 값을 남기지 않는다
        key={familyUuid}
        initialCategories={categories}
        familyUuid={familyUuid}
        hasInitialError={hasError}
      />
    </div>
  );
}
