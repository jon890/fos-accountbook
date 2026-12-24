import { getDatePartsInTimezone } from "@/lib/utils/date-timezone";
import type {
  RecurringExpenseMonthStatus,
  RecurringExpenseRecordMode,
  RecurringExpenseSchedule,
} from "@/types/recurring-expense";

export const ALL_MONTHS: readonly number[] = [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12];

export const RECORD_MODE_LABEL: Record<RecurringExpenseRecordMode, string> = {
  AUTO: "자동 기록",
  CONFIRM: "확인하고 기록",
};

/** 「YYYY-MM」 이나 「YYYY-MM-DD」 의 달을 「6월」 로 적는다. */
export function monthLabel(yearMonth: string): string {
  return `${Number(yearMonth.slice(5, 7))}월`;
}

/** 「YYYY-MM-DD」 를 「6월 30일」 로 적는다. */
export function monthDayLabel(date: string): string {
  return `${monthLabel(date)} ${Number(date.slice(8, 10))}일`;
}

/** 「매월 25일」, 「6월, 12월 말일」 */
export function payScheduleLabel(schedule: RecurringExpenseSchedule): string {
  const months =
    schedule.payMonths.length === ALL_MONTHS.length
      ? "매월"
      : schedule.payMonths.map((month) => `${month}월`).join(", ");
  return `${months} ${schedule.lastDay ? "말일" : `${schedule.dayOfMonth}일`}`;
}

/** @param queriedMonth 조회한 달의 이름. 「이번 달」 이나 「6월」 */
export function monthStatusLabel(
  status: RecurringExpenseMonthStatus,
  queriedMonth: string,
): string {
  switch (status) {
    case "NOT_DUE":
      return `${queriedMonth} 납부 없음`;
    case "RECORDED":
      return `${queriedMonth} 반영됨`;
    case "NOT_APPLIED":
      return "다음 납부부터 적용";
    case "PENDING":
      return "확인 필요";
    case "SCHEDULED":
      return "예정";
    case "MISSED":
      return "기록 안 됨";
  }
}

/**
 * 확인해서 기록할 때 고를 수 있는 날짜. 납부 달의 전달 1일부터 오늘과 예정일 가운데 늦은 날까지다.
 * 백엔드가 같은 규칙으로 판정하며, 오늘은 한국 시간이다.
 */
export function confirmDateRange(
  yearMonth: string,
  dueDate: string,
  today = getDatePartsInTimezone("Asia/Seoul").date,
): { min: string; max: string } {
  const [year, month] = yearMonth.split("-").map(Number);
  const previous = month === 1 ? [year - 1, 12] : [year, month - 1];
  return {
    min: `${previous[0]}-${String(previous[1]).padStart(2, "0")}-01`,
    max: today > dueDate ? today : dueDate,
  };
}
