import { FolderTree } from "lucide-react";

interface CategoriesHeroProps {
  familyName: string | null;
  categoryCount: number;
}

export function CategoriesHero({
  familyName,
  categoryCount,
}: CategoriesHeroProps) {
  return (
    <div className="flex flex-wrap items-end justify-between gap-4">
      <div>
        <p className="workspace-kicker mb-1">{familyName ?? "가족"} · 관리</p>
        <h1 className="workspace-page-title">카테고리 관리</h1>
        <p className="mt-1 text-sm text-workspace-muted">지출과 수입을 분류하는 카테고리를 관리해요</p>
      </div>
      <div className="workspace-badge"><FolderTree className="size-4" /> <span className="num">{categoryCount}개 등록됨</span></div>
    </div>
  );
}
