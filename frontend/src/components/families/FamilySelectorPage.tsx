"use client";

import { refreshFamilyViewsAction } from "@/actions/family/refresh-family-views-action";
import { setDefaultFamilyAction } from "@/actions/user/set-default-family-action";
import { loadDocument } from "@/lib/client/load-document";
import { useSessionRefresh } from "@/lib/client/use-session-refresh";
import type { Family } from "@/types/family";
import { useAppRouter } from "@/lib/client/navigation";
import { FamilySelector } from "./FamilySelector";
import { useTransition } from "react";
import { toast } from "sonner";

/**
 * 가족 선택 페이지 (Client Component)
 * FamilySelector가 직접 가족 목록을 페칭하므로 별도 prop이 필요 없음
 */
export function FamilySelectorPage() {
  const router = useAppRouter();
  const { refreshSession } = useSessionRefresh();
  const [isActionPending, startActionTransition] = useTransition();
  const isPending = isActionPending || router.isPending;

  const handleFamilySelect = (family: Family) => {
    startActionTransition(async () => {
      try {
        const result = await setDefaultFamilyAction(family.uuid);

        if (!result.success || !(await refreshSession(family.uuid))) {
          toast.error("가족 선택에 실패했습니다.");
          return;
        }

        // 가족은 이미 골랐다. 화면을 새로 받지 못해도 선택 실패로 알리지 않는다
        const isRefreshed = await refreshFamilyViewsAction().then(
          (refreshed) => refreshed.success,
          () => false,
        );
        if (isRefreshed) {
          router.push("/calendar");
        } else {
          // 미리 받은 옛 화면이 남아 있을 수 있다. 문서를 새로 불러 그 화면을 쓰지 않는다
          loadDocument("/calendar");
        }
      } catch {
        toast.error("가족 선택에 실패했습니다.");
      }
    });
  };

  const handleCreateFamily = () => {
    startActionTransition(() => {
      router.push("/families/create");
    });
  };

  return (
    <FamilySelector
      onFamilySelect={handleFamilySelect}
      onCreateFamily={handleCreateFamily}
      isPending={isPending}
    />
  );
}
