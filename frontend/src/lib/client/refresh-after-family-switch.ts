import type { useAppRouter } from "@/lib/client/navigation";

type FamilySwitchRouter = Pick<ReturnType<typeof useAppRouter>, "replace" | "refresh">;

/**
 * 가족을 바꾼 뒤 현재 화면을 새 가족의 데이터로 다시 그린다.
 * 카테고리와 결제수단은 가족마다 다르므로 주소에 남은 이전 가족의 두 필터를 지운다.
 * 남겨 두면 새 가족의 내역이 비어 보인다.
 */
export function refreshAfterFamilySwitch(router: FamilySwitchRouter) {
  const url = new URL(window.location.href);
  const familyFilters = ["categoryId", "paymentMethodId"].filter((key) => url.searchParams.has(key));
  if (familyFilters.length > 0) {
    familyFilters.forEach((key) => url.searchParams.delete(key));
    router.replace(`${url.pathname}${url.search}`);
  }
  // 헤더와 레이아웃도 새 가족으로 바꿔야 하므로 주소를 바꾼 뒤에도 전체를 다시 불러온다
  router.refresh();
}
