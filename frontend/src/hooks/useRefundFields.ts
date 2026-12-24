import { getDatePartsInTimezone } from "@/lib/utils/date-timezone";
import { useState } from "react";

interface RefundValue {
  refundAmount: number;
  refundedOn: string | null;
}

export interface RefundFields {
  /** 입력 칸에 보이는 글자. 비어 있으면 환급이 없다 */
  input: string;
  refundAmount: number;
  refundedOn: string;
  /** 창을 열 때와 달라졌는지. 달라진 경우에만 서버로 보낸다 */
  changed: boolean;
  onInputChange: (input: string) => void;
  onRefundedOnChange: (date: string) => void;
}

/** 환급받은 날짜의 기준은 브라우저 시간대가 아니라 한국 시간이다. 백엔드도 한국 시간 오늘까지만 받는다 */
export function getKoreanToday(): string {
  return getDatePartsInTimezone("Asia/Seoul").date;
}

/** 지출 등록과 수정 창의 환급 입력. 창을 연 때의 값을 기준으로 바뀌었는지 본다. */
export function useRefundFields(
  value: RefundValue = { refundAmount: 0, refundedOn: null },
): RefundFields {
  const [initial] = useState(() => ({
    refundAmount: value.refundAmount,
    refundedOn: value.refundedOn ?? "",
  }));
  const [input, setInput] = useState(
    initial.refundAmount > 0 ? String(initial.refundAmount) : "",
  );
  const [refundedOn, setRefundedOn] = useState(initial.refundedOn);
  const refundAmount = Number(input);

  function handleInputChange(nextInput: string) {
    setInput(nextInput);

    const nextAmount = Number(nextInput);
    if (nextAmount === refundAmount) return;
    if (nextAmount === initial.refundAmount) {
      // 고쳤다가 원래 금액으로 되돌리면 바꾼 것이 없으므로 날짜도 되돌린다
      setRefundedOn(initial.refundedOn);
    } else {
      setRefundedOn(nextAmount > 0 ? getKoreanToday() : "");
    }
  }

  return {
    input,
    refundAmount,
    refundedOn,
    changed:
      refundAmount !== initial.refundAmount ||
      (refundAmount > 0 && refundedOn !== initial.refundedOn),
    onInputChange: handleInputChange,
    onRefundedOnChange: setRefundedOn,
  };
}
