import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { getKoreanToday, type RefundFields } from "@/hooks/useRefundFields";

interface RefundFormFieldsProps {
  refund: RefundFields;
  errors?: Record<string, string[] | undefined>;
}

/** 지출의 환급 입력. 바꾸지 않은 환급은 보내지 않아 창을 연 사이 다른 사람이 적은 값을 지우지 않는다. */
export function RefundFormFields({ refund, errors }: RefundFormFieldsProps) {
  const hasRefund = refund.refundAmount > 0;

  return (
    <section className="space-y-4 rounded-workspace border border-workspace-line bg-workspace-canvas p-4">
      <div><p className="workspace-section-title">환급</p><p className="mt-1 text-xs text-workspace-muted">환급받은 금액은 실부담액에서 제외돼요.</p></div>
      <div className="space-y-2">
        <Label htmlFor="refundAmountInput">환급받은 금액(선택)</Label>
        <Input
          id="refundAmountInput"
          type="number"
          inputMode="decimal"
          min={0}
          step="any"
          placeholder="나눠 받았으면 받은 금액의 합계"
          value={refund.input}
          onChange={(e) => refund.onInputChange(e.target.value)}
        />
        {errors?.refundAmount && (
          <p className="text-sm text-expense">{errors.refundAmount[0]}</p>
        )}
      </div>

      {hasRefund && (
        <div className="space-y-2">
          <Label htmlFor="refundedOnInput">환급받은 날짜</Label>
          <Input
            id="refundedOnInput"
            type="date"
            max={getKoreanToday()}
            value={refund.refundedOn}
            onChange={(e) => refund.onRefundedOnChange(e.target.value)}
          />
          {errors?.refundedOn && (
            <p className="text-sm text-expense">{errors.refundedOn[0]}</p>
          )}
        </div>
      )}

      {refund.changed && (
        <input type="hidden" name="refundAmount" value={refund.refundAmount} />
      )}
      {refund.changed && hasRefund && (
        <input type="hidden" name="refundedOn" value={refund.refundedOn} />
      )}
    </section>
  );
}
