"use client";

import { getFamiliesAction } from "@/actions/family/get-families-action";
import { getSelectedFamilyAction } from "@/actions/family/get-selected-family-action";
import { selectFamilyAction } from "@/actions/family/select-family-action";
import { publishScreenFamily } from "@/components/families/screen-family";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { useSessionRefresh } from "@/lib/client/use-session-refresh";
import type { Family } from "@/types/family";
import { Loader2, Users } from "lucide-react";
import { useAppRouter } from "@/lib/client/navigation";
import { refreshAfterFamilySwitch } from "@/lib/client/refresh-after-family-switch";
import { toast } from "sonner";
import { useEffect, useRef, useState, useTransition } from "react";

/** 탭끼리 보고 있는 가족을 알리는 채널 */
const FAMILY_CHANNEL = "selected-family";

interface FamilySelectorDropdownProps {
  /** 세션의 기본 가족. 설정 화면처럼 헤더 밖에서 바뀌면 목록과 선택을 다시 불러온다 */
  selectedFamilyUuid: string | null;
}

export function FamilySelectorDropdown({
  selectedFamilyUuid,
}: FamilySelectorDropdownProps) {
  const router = useAppRouter();
  const { refreshSession } = useSessionRefresh();
  const [families, setFamilies] = useState<Family[]>([]);
  const [selectedFamily, setSelectedFamily] = useState<string>("");
  const [loading, setLoading] = useState(true);
  const [isSelecting, startSelectTransition] = useTransition();
  const isPending = isSelecting || router.isPending;
  const routerRef = useRef(router);
  useEffect(() => {
    routerRef.current = router;
  });

  // effect 에서 부르므로 상태는 Promise 콜백 안에서만 바꾼다. loading 의 초기값은 true 다
  const loadFamilies = (isStale: () => boolean) =>
    // 가족 목록과 선택된 가족을 병렬로 가져오기
    Promise.all([getFamiliesAction(), getSelectedFamilyAction()])
      .then(async ([familiesResult, selectedFamilyResult]) => {
        if (isStale() || !familiesResult.success || !familiesResult.data) {
          return;
        }

        setFamilies(familiesResult.data);

        // 쿠키에 저장된 선택된 가족이 있으면 사용
        if (
          selectedFamilyResult.success &&
          selectedFamilyResult.data &&
          familiesResult.data.some((f) => f.uuid === selectedFamilyResult.data)
        ) {
          setSelectedFamily(selectedFamilyResult.data);
        } else if (familiesResult.data.length > 0) {
          // 쿠키에 없거나 유효하지 않으면 첫 번째 가족을 선택하고 쿠키에 저장
          const firstFamilyUuid = familiesResult.data[0].uuid;
          setSelectedFamily(firstFamilyUuid);

          // 쿠키에도 저장 (특히 가족이 1개일 때 중요)
          const result = await selectFamilyAction(firstFamilyUuid);
          if (!result.success) {
            setSelectedFamily("");
            return;
          }
          await refreshSession(firstFamilyUuid);
        }
      })
      .catch((err) => {
        console.error("Failed to load initial data:", err);
      })
      .finally(() => {
        if (!isStale()) setLoading(false);
      });

  useEffect(() => {
    let stale = false;
    loadFamilies(() => stale);
    return () => {
      stale = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selectedFamilyUuid]);

  // 서버가 가족이 달라 저장을 거절하면 응답에 새 가족의 화면을 실어 보낸다. 주소에 남은 이전 가족의 카테고리 필터는 여기서 지운다
  const shownFamilyUuid = useRef(selectedFamilyUuid);
  useEffect(() => {
    publishScreenFamily(selectedFamilyUuid);
    if (shownFamilyUuid.current === selectedFamilyUuid) return;
    shownFamilyUuid.current = selectedFamilyUuid;
    if (new URLSearchParams(window.location.search).has("categoryId")) {
      refreshAfterFamilySwitch(routerRef.current);
    }
  }, [selectedFamilyUuid]);

  // 다른 탭이 가족을 바꾸면 이 탭의 저장도 그 가족으로 간다. 화면을 새 가족으로 맞춘다
  useEffect(() => {
    if (typeof BroadcastChannel === "undefined") return;
    const channel = new BroadcastChannel(FAMILY_CHANNEL);
    channel.onmessage = (event: MessageEvent<string | null>) => {
      if (event.data !== selectedFamilyUuid) refreshAfterFamilySwitch(routerRef.current);
    };
    channel.postMessage(selectedFamilyUuid);
    return () => channel.close();
  }, [selectedFamilyUuid]);

  const handleFamilyChange = (familyUuid: string) => {
    const previousFamilyUuid = selectedFamily;

    startSelectTransition(async () => {
      setSelectedFamily(familyUuid);

      try {
        // Server Action을 통해 쿠키에 저장
        const result = await selectFamilyAction(familyUuid);
        if (!result.success) {
          setSelectedFamily(previousFamilyUuid);
          toast.error("가족 전환에 실패했습니다.");
          return;
        }
        // 액션이 성공하면 서버는 이미 새 가족으로 저장한다. 세션 갱신이 실패했다고 이전 가족을 보이면 화면과 저장이 어긋난다
        await refreshSession(familyUuid).catch(() => false);

        // 페이지 새로고침하여 선택된 가족의 데이터 표시
        startSelectTransition(() => {
          refreshAfterFamilySwitch(router);
        });
      } catch {
        setSelectedFamily(previousFamilyUuid);
        toast.error("가족 전환에 실패했습니다.");
        // 응답을 못 받았어도 서버는 가족을 바꿨을 수 있다. 화면을 서버의 선택에 맞춘다
        refreshAfterFamilySwitch(router);
      }
    });
  };

  if (loading) {
    return (
      <div className="w-32 md:w-40 h-8 md:h-9 bg-bg-muted animate-pulse rounded-md"></div>
    );
  }

  if (families.length === 0) {
    return null;
  }

  return (
    <Select
      value={selectedFamily}
      onValueChange={handleFamilyChange}
      disabled={isPending}
    >
      <SelectTrigger
        className="w-32 md:w-40 h-8 md:h-9 text-xs md:text-sm"
        aria-label={isPending ? "가족 전환 중" : "가족 선택"}
      >
        {isPending ? (
          <span className="inline-flex items-center gap-1">
            <Loader2 className="size-3 animate-spin md:size-4" />
            전환 중...
          </span>
        ) : (
          <>
            <Users className="w-3 h-3 md:w-4 md:h-4 mr-1 md:mr-2" />
            <SelectValue placeholder="가족 선택" />
          </>
        )}
      </SelectTrigger>
      <SelectContent>
        {families.map((family) => (
          <SelectItem key={family.uuid} value={family.uuid}>
            {family.name}
          </SelectItem>
        ))}
      </SelectContent>
    </Select>
  );
}
