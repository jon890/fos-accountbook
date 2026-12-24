import type { useAppRouter } from "@/lib/client/navigation";

type FamilySwitchRouter = Pick<ReturnType<typeof useAppRouter>, "replace" | "refresh">;

/**
 * 가족을 바꾼 뒤 현재 화면을 새 가족의 데이터로 다시 그린다.
 * 카테고리는 가족마다 다르므로 주소에 남은 이전 가족의 카테고리 필터를 지운다.
 * 남겨 두면 새 가족의 내역이 비어 보인다.
 */
export function refreshAfterFamilySwitch(router: FamilySwitchRouter) {
  const url = new URL(window.location.href);
  if (url.searchParams.has("categoryId")) {
    url.searchParams.delete("categoryId");
    router.replace(`${url.pathname}${url.search}`);
  }
  // 헤더와 레이아웃도 새 가족으로 바꿔야 하므로 주소를 바꾼 뒤에도 전체를 다시 불러온다
  router.refresh();
}
