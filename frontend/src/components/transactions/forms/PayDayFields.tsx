import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Switch } from "@/components/ui/switch";

interface PayDayFieldsProps {
  label: string;
  lastDayLabel: string;
  placeholder: string;
  dayOfMonth: number | undefined;
  onDayOfMonthChange?: (day: number | undefined) => void;
  lastDay: boolean;
  onLastDayChange?: (lastDay: boolean) => void;
  /** 폼에 싣지 않으려면 false. 수정 창은 바꾼 값만 보낸다 */
  submit?: boolean;
}

/** 정기 등록의 날짜(1~31일)와 말일 선택. 말일이면 날짜를 싣지 않는다. */
export function PayDayFields({
  label,
  lastDayLabel,
  placeholder,
  dayOfMonth,
  onDayOfMonthChange,
  lastDay,
  onLastDayChange,
  submit = true,
}: PayDayFieldsProps) {
  return (
    <>
      <Label htmlFor="dayOfMonth">{label} *</Label>
      <div className="relative">
        <Input
          id="dayOfMonth"
          name={submit ? "dayOfMonth" : undefined}
          type="number"
          placeholder={placeholder}
          min={1}
          max={31}
          className="pr-8"
          disabled={lastDay}
          value={lastDay ? "" : (dayOfMonth ?? "")}
          onChange={(e) =>
            onDayOfMonthChange?.(e.target.value === "" ? undefined : Number(e.target.value))
          }
        />
        <span className="absolute right-3 top-1/2 -translate-y-1/2 text-sm text-fg-muted">
          일
        </span>
      </div>
      <div className="flex min-h-11 items-center justify-between gap-4">
        <Label htmlFor="lastDay">{lastDayLabel}</Label>
        <Switch id="lastDay" checked={lastDay} onClick={() => onLastDayChange?.(!lastDay)} />
      </div>
      {submit && <input type="hidden" name="lastDay" value={String(lastDay)} />}
    </>
  );
}
