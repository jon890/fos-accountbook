/**
 * 카테고리 관련 타입
 */

import {
  createCategorySchema,
  updateCategorySchema,
} from "@/lib/schemas/category";
import z from "zod";

/**
 * 카테고리 응답
 */
export interface CategoryResponse {
  uuid: string;
  familyUuid: string;
  type: "EXPENSE" | "INCOME";
  name: string;
  icon: string | null; // 이모지 또는 아이콘 이름. 비어 있을 수 있다
  color?: string; // #RRGGBB(기본 카테고리와 예전 값) 또는 oklch(L C H)(팔레트에서 고른 값)
  excludeFromBudget?: boolean;
  createdAt: string;
  updatedAt: string;
}

export type CreateCategoryInput = z.infer<typeof createCategorySchema>;
export type UpdateCategoryInput = z.infer<typeof updateCategorySchema>;
