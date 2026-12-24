import { useCallback, useEffect, useRef } from "react";

/**
 * 저장하거나 지우는 동안 ESC, 바깥 누르기, 닫기 버튼으로 창이 닫히지 않게 한다.
 * 그 사이 닫으면 실패를 알리지 못한 채 적던 값이 사라지고, 늦게 온 응답이 새로 연 창을 닫는다.
 *
 * 닫으려는 순간에만 보는 값이라 state 가 아니라 ref 에 둔다. 저장이 진행되는 동안 창을 다시 그리지 않는다.
 */
export function useDialogBusy(onOpenChange: (open: boolean) => void) {
  const isBusy = useRef(false);
  const onBusyChange = useCallback((next: boolean) => {
    isBusy.current = next;
  }, []);

  function handleOpenChange(open: boolean) {
    if (!isBusy.current) onOpenChange(open);
  }

  return { onBusyChange, handleOpenChange };
}

/** 창의 본문이 응답을 기다리는지 창에 알린다. 기다리던 본문이 사라지면 기다리지 않는 것으로 되돌린다. */
export function useReportBusy(isBusy: boolean, onBusyChange: (isBusy: boolean) => void) {
  useEffect(() => {
    onBusyChange(isBusy);
    return () => onBusyChange(false);
  }, [isBusy, onBusyChange]);
}
