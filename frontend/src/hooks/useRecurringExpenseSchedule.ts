import { ALL_MONTHS } from "@/lib/utils/recurring-expense-schedule";
import type {
  RecurringExpenseRecordMode,
  RecurringExpenseSchedule,
} from "@/types/recurring-expense";
import { useState } from "react";

interface RecurringExpenseScheduleValue extends RecurringExpenseSchedule {
  recordMode: RecurringExpenseRecordMode;
}

const sameMonths = (a: readonly number[], b: readonly number[]) =>
  a.length === b.length && a.every((month, index) => month === b[index]);

/**
 * 정기 지출 등록과 수정 창의 납부하는 달, 납부일, 기록 방식.
 *
 * 수정 창은 창을 연 때의 값과 달라진 것만 보낸다. 백엔드는 일정이 바뀌면 다음 날부터 적용하고 확인 대기를 거두므로,
 * 고치지 않은 일정을 보내 그 사이 다른 구성원이 바꾼 값을 되돌리지 않게 한다.
 */
export function useRecurringExpenseSchedule(value?: RecurringExpenseScheduleValue) {
  const [initial] = useState(value);
  const initialMonths = initial?.payMonths ?? ALL_MONTHS;
  const startsEveryMonth = initialMonths.length === ALL_MONTHS.length;
  // 말일 설정의 dayOfMonth 는 31 로 온다. 사용자가 고른 날짜가 아니므로 비워 둔다
  const initialDay = initial?.lastDay ? undefined : initial?.dayOfMonth;
  const initialLastDay = initial?.lastDay ?? false;
  const initialRecordMode = initial?.recordMode ?? "AUTO";

  const [dayOfMonth, setDayOfMonth] = useState(initialDay);
  const [lastDay, setLastDay] = useState(initialLastDay);
  const [everyMonth, setEveryMonth] = useState(startsEveryMonth);
  const [pickedMonths, setPickedMonths] = useState<readonly number[]>(
    startsEveryMonth ? [] : initialMonths,
  );
  const [recordMode, setRecordMode] = useState<RecurringExpenseRecordMode>(initialRecordMode);

  const payMonths = everyMonth ? ALL_MONTHS : pickedMonths;

  return {
    dayOfMonth,
    lastDay,
    everyMonth,
    payMonths,
    recordMode,
    changed: {
      payDay: lastDay !== initialLastDay || (!lastDay && dayOfMonth !== initialDay),
      payMonths: !sameMonths(payMonths, initialMonths),
      recordMode: recordMode !== initialRecordMode,
    },
    setDayOfMonth,
    setLastDay,
    setEveryMonth,
    setRecordMode,
    toggleMonth(month: number) {
      setPickedMonths((months) =>
        months.includes(month)
          ? months.filter((picked) => picked !== month)
          : [...months, month].sort((a, b) => a - b),
      );
    },
    reset() {
      setDayOfMonth(initialDay);
      setLastDay(initialLastDay);
      setEveryMonth(startsEveryMonth);
      setPickedMonths(startsEveryMonth ? [] : initialMonths);
      setRecordMode(initialRecordMode);
    },
  };
}

export type RecurringExpenseScheduleFields = ReturnType<typeof useRecurringExpenseSchedule>;
