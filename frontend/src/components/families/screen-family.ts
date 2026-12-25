"use client";

import { useState, useSyncExternalStore } from "react";

let screenFamilyUuid: string | null = null;
const listeners = new Set<() => void>();

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

/** 헤더가 지금 화면을 그린 가족을 알린다. 서버가 화면과 함께 보낸 값만 넣는다 */
export function publishScreenFamily(familyUuid: string | null) {
  screenFamilyUuid = familyUuid;
  listeners.forEach((listener) => listener());
}

/**
 * 이 탭의 화면이 보이고 있는 가족. 저장할 때 함께 보내 서버가 지금 고른 가족과 대조하게 한다 (저장소 루트의 docs/features/family-switch-race/design.md).
 * 세션이나 쿠키는 다른 탭이 바꾸면 화면보다 먼저 바뀌므로 화면의 가족으로 쓸 수 없다.
 */
export function useScreenFamily(): string | null {
  return useSyncExternalStore(
    subscribe,
    () => screenFamilyUuid,
    () => null,
  );
}

/**
 * 창을 연 때의 화면 가족. 입력한 내용은 그 가족의 것이라, 연 뒤에 화면이 다른 가족으로 바뀌어도 처음 가족을 보내 서버가 거절하게 한다.
 * 화면의 가족을 아직 모르면 빈 문자열이고, 서버는 이것도 거절한다.
 *
 * @param open 닫혀 있어도 남아 있는 창은 열림 여부를 넘긴다. 열 때만 만드는 창 본문은 생략한다
 */
export function useFamilyAtOpen(open = true): string {
  const screenFamilyUuid = useScreenFamily();
  const [familyAtOpen, setFamilyAtOpen] = useState<string | null>(null);
  const current = open ? (familyAtOpen ?? screenFamilyUuid) : null;
  if (current !== familyAtOpen) setFamilyAtOpen(current);
  return current ?? "";
}
