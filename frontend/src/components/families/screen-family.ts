"use client";

import { useSyncExternalStore } from "react";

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
 * 이 탭의 화면이 보이고 있는 가족. 저장할 때 함께 보내 서버가 지금 고른 가족과 대조하게 한다 (ADR-F44).
 * 세션이나 쿠키는 다른 탭이 바꾸면 화면보다 먼저 바뀌므로 화면의 가족으로 쓸 수 없다.
 */
export function useScreenFamily(): string | null {
  return useSyncExternalStore(
    subscribe,
    () => screenFamilyUuid,
    () => null,
  );
}
