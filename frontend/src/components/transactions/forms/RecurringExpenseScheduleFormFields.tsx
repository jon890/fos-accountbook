import { PayDayFields } from "@/components/transactions/forms/PayDayFields";
import { DETACHED_FORM } from "@/components/transactions/forms/detached-form";
import { Button } from "@/components/ui/button";
import { Label } from "@/components/ui/label";
import { RadioGroup, RadioGroupItem } from "@/components/ui/radio-group";
import type { RecurringExpenseScheduleFields } from "@/hooks/useRecurringExpenseSchedule";
import { cn } from "@/lib/client/utils";
import { ALL_MONTHS } from "@/lib/utils/recurring-expense-schedule";
import type { RecurringExpenseRecordMode } from "@/types/recurring-expense";

interface RecurringExpenseScheduleFormFieldsProps {
  schedule: RecurringExpenseScheduleFields;
  /** 바꾼 값만 싣는다. 수정 창이 쓴다 */
  submitChangedOnly?: boolean;
  errors?: Record<string, string[] | undefined>;
}

interface ChoiceProps {
  value: string;
  label: string;
  selected: boolean;
}

function Choice({ value, label, selected }: ChoiceProps) {
  return (
    <RadioGroupItem
      value={value}
      className={cn(
        "aspect-auto flex min-h-11 flex-1 items-center justify-center rounded-lg border-0 px-2 py-2 text-sm font-semibold shadow-none transition-all",
        selected ? "bg-bg-elev text-fg shadow-sm" : "text-fg-muted hover:text-fg",
      )}
    >
      {label}
    </RadioGroupItem>
  );
}

/** 정기 지출의 납부하는 달, 납부일과 말일, 기록 방식 입력. */
export function RecurringExpenseScheduleFormFields({
  schedule,
  submitChangedOnly = false,
  errors,
}: RecurringExpenseScheduleFormFieldsProps) {
  const { everyMonth, payMonths, recordMode, lastDay, changed } = schedule;

  return (
    <>
      <div className="space-y-2">
        <Label>납부하는 달 *</Label>
        <RadioGroup
          form={DETACHED_FORM}
          value={everyMonth ? "every" : "pick"}
          onValueChange={(value) => schedule.setEveryMonth(value === "every")}
          aria-label="납부 주기"
          className="flex gap-1 rounded-xl bg-bg-muted p-1"
        >
          <Choice value="every" label="매달" selected={everyMonth} />
          <Choice value="pick" label="달 고르기" selected={!everyMonth} />
        </RadioGroup>
        {!everyMonth && (
          <div role="group" aria-label="납부하는 달" className="grid grid-cols-4 gap-2 md:grid-cols-6">
            {ALL_MONTHS.map((month) => (
              <Button
                key={month}
                type="button"
                variant="outline"
                aria-pressed={payMonths.includes(month)}
                className="min-h-11 aria-pressed:border-brand-500 aria-pressed:bg-brand-50 aria-pressed:text-brand-700"
                onClick={() => schedule.toggleMonth(month)}
              >
                {month}월
              </Button>
            ))}
          </div>
        )}
        {(!submitChangedOnly || changed.payMonths) && (
          <input type="hidden" name="payMonths" value={payMonths.join(",")} />
        )}
        {errors?.payMonths && <p className="text-sm text-expense">{errors.payMonths[0]}</p>}
      </div>

      <div className="space-y-2">
        <PayDayFields
          label="납부일"
          lastDayLabel="말일"
          placeholder="25"
          dayOfMonth={schedule.dayOfMonth}
          onDayOfMonthChange={schedule.setDayOfMonth}
          lastDay={lastDay}
          onLastDayChange={schedule.setLastDay}
          submit={!submitChangedOnly || changed.payDay}
        />
        <p className="text-xs text-fg-subtle">
          {lastDay
            ? "납부하는 달의 마지막 날로 봐요"
            : "1~31일 중에서 고르고, 없는 날짜는 그달 말일로 봐요"}
        </p>
        {errors?.dayOfMonth && <p className="text-sm text-expense">{errors.dayOfMonth[0]}</p>}
      </div>

      <div className="space-y-2">
        <Label>기록 방식 *</Label>
        <RadioGroup
          form={DETACHED_FORM}
          value={recordMode}
          onValueChange={(value) => schedule.setRecordMode(value as RecurringExpenseRecordMode)}
          aria-label="기록 방식"
          className="flex gap-1 rounded-xl bg-bg-muted p-1"
        >
          <Choice value="AUTO" label="자동 기록" selected={recordMode === "AUTO"} />
          <Choice value="CONFIRM" label="확인하고 기록" selected={recordMode === "CONFIRM"} />
        </RadioGroup>
        <p className="text-xs text-fg-subtle">
          {recordMode === "AUTO"
            ? "정해 둔 금액으로 납부일에 자동으로 기록해요"
            : "납부일 7일 전부터 정기 등록 화면에서 금액과 날짜를 확인하고 기록해요"}
        </p>
        {!submitChangedOnly && (
          <p className="text-xs text-fg-subtle">저장한 다음 날부터 적용돼요</p>
        )}
        {(!submitChangedOnly || changed.recordMode) && (
          <input type="hidden" name="recordMode" value={recordMode} />
        )}
        {errors?.recordMode && <p className="text-sm text-expense">{errors.recordMode[0]}</p>}
      </div>
    </>
  );
}
