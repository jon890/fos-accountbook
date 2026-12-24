"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { useSearchParams } from "next/navigation";
import { useAppRouter } from "@/lib/client/navigation";
import { Search, X } from "lucide-react";
import { Input } from "@/components/ui/input";
import { cn } from "@/lib/client/utils";

export function SearchBar() {
  const router = useAppRouter();
  const searchParams = useSearchParams();
  const [value, setValue] = useState(searchParams.get("q") ?? "");
  const [isMobileOpen, setIsMobileOpen] = useState(false);
  const timerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  // 디바운스를 기다리는 동안 탭이나 필터가 바뀔 수 있어 주소를 바꾸는 시점의 값을 읽는다
  const latestSearchParams = useRef(searchParams);
  useEffect(() => {
    latestSearchParams.current = searchParams;
  }, [searchParams]);
  // 화면을 떠난 뒤 타이머가 돌면 내역 화면으로 다시 끌려온다
  useEffect(
    () => () => {
      if (timerRef.current) clearTimeout(timerRef.current);
    },
    []
  );
  // 검색 칸은 전환 대기 중에도 입력을 받는다. 막으면 디바운스 뒤 포커스가 빠지고
  // 이어서 친 글자가 버려진다. 대기 표시는 결과 영역의 aria-busy 와 흐림이 맡는다 (ADR-F39).
  const pushQ = useCallback(
    (q: string) => {
      const params = new URLSearchParams(latestSearchParams.current.toString());
      if (q) {
        params.set("q", q);
      } else {
        params.delete("q");
      }
      params.delete("limit");
      router.replace(`/transactions?${params.toString()}`);
    },
    [router]
  );

  const handleChange = (newValue: string) => {
    setValue(newValue);
    if (timerRef.current) clearTimeout(timerRef.current);
    // 300ms 디바운스: 마지막 입력 후 300ms 경과 시 URL 갱신
    timerRef.current = setTimeout(() => { pushQ(newValue); }, 300);
  };

  const clear = () => {
    setValue("");
    if (timerRef.current) clearTimeout(timerRef.current);
    pushQ("");
    setIsMobileOpen(false);
  };

  const inputClass = "pl-8 pr-8 h-9 text-sm bg-bg-elev border-border placeholder:text-fg-muted";

  return (
    <>
      {/* 데스크톱: 항상 노출 */}
      <div className="hidden md:flex items-center relative w-60 shrink-0">
        <Search
          size={14}
          className="absolute left-3 text-fg-muted pointer-events-none"
          aria-hidden="true"
        />
        <Input
          type="text"
          placeholder="메모, 카테고리 검색"
          value={value}
          onChange={(e) => handleChange(e.target.value)}
          className={inputClass}
          aria-label="거래 내역 검색"
        />
        {value && (
          <button
            onClick={clear}
            className="absolute right-2.5 text-fg-muted hover:text-fg"
            aria-label="검색어 지우기"
          >
            <X size={14} aria-hidden="true" />
          </button>
        )}
      </div>

      {/* 모바일: 아이콘 클릭 시 expand */}
      <div className="md:hidden">
        {isMobileOpen ? (
          <div className="flex items-center gap-2">
            <div className="relative flex-1">
              <Search
                size={14}
                className="absolute left-3 top-1/2 -translate-y-1/2 text-fg-muted pointer-events-none"
                aria-hidden="true"
              />
              <Input
                autoFocus
                type="text"
                placeholder="메모, 카테고리 검색"
                value={value}
                onChange={(e) => handleChange(e.target.value)}
                className={cn(inputClass, "w-full")}
                aria-label="거래 내역 검색"
              />
            </div>
            <button
              onClick={clear}
              className="shrink-0 p-1 text-fg-muted hover:text-fg"
              aria-label="검색 닫기"
            >
              <X size={16} aria-hidden="true" />
            </button>
          </div>
        ) : (
          <button
            onClick={() => setIsMobileOpen(true)}
            className="p-2 text-fg-muted hover:text-fg"
            aria-label="검색 열기"
          >
            <Search size={18} aria-hidden="true" />
          </button>
        )}
      </div>
    </>
  );
}
