"use client";

import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import type { CategoryResponse } from "@/types/category";
import { Edit2, EyeOff, Trash2 } from "lucide-react";
import type { CSSProperties, MouseEvent } from "react";

interface CategoryItemProps {
  category: CategoryResponse;
  onEdit: (category: CategoryResponse) => void;
  onDelete: (category: CategoryResponse) => void;
}

export function CategoryItem({
  category,
  onEdit,
  onDelete,
}: CategoryItemProps) {
  const colorStyle = {
    "--cat-color": category.color ?? "var(--color-brand-500)",
  } as CSSProperties;

  const handleEditClick = (event: MouseEvent<HTMLButtonElement>) => {
    event.stopPropagation();
    onEdit(category);
  };

  const handleDeleteClick = (event: MouseEvent<HTMLButtonElement>) => {
    event.stopPropagation();
    onDelete(category);
  };

  return (
    <li className="flex items-center gap-3 p-4 hover:bg-workspace-canvas md:px-6" style={colorStyle}>
      <button type="button" className="flex min-w-0 flex-1 items-center gap-3 text-left focus-visible:outline-2 focus-visible:outline-workspace-accent" onClick={() => onEdit(category)}>
        <span aria-hidden="true" className="flex size-11 shrink-0 items-center justify-center rounded-lg bg-[color-mix(in_srgb,var(--cat-color)_16%,transparent)] text-xl text-[var(--cat-color)]">
          {category.icon}
        </span>
        <span className="min-w-0">
          <span className="block truncate text-sm font-semibold text-workspace-ink md:text-base">{category.name}</span>
          <span className="mt-1 flex flex-wrap items-center gap-2 text-xs text-workspace-muted">
            <span className="size-2.5 rounded-full bg-[var(--cat-color)]" aria-hidden="true" />
            {category.excludeFromBudget ? <Badge variant="secondary" className="gap-1"><EyeOff className="size-3" />예산 제외</Badge> : category.type === "EXPENSE" ? "예산 포함" : "수입 분류"}
          </span>
        </span>
      </button>
      <div className="flex shrink-0 gap-1">
        <Button variant="ghost" size="icon" className="size-11" onClick={handleEditClick} aria-label={`${category.name} 수정`}><Edit2 className="size-4 text-workspace-muted" /></Button>
        <Button variant="ghost" size="icon" className="size-11" onClick={handleDeleteClick} aria-label={`${category.name} 삭제`}><Trash2 className="size-4 text-workspace-danger" /></Button>
      </div>
    </li>
  );
}
