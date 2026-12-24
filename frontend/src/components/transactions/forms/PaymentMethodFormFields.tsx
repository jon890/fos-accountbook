import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import type { PaymentMethodField } from "@/hooks/usePaymentMethodField";
import { PAYMENT_METHOD_NAME_MAX_LENGTH } from "@/lib/schemas/payment-method";
import { useRef, type KeyboardEvent } from "react";

const NONE = "none";
const NEW = "new";
/**
 * 선택 칸을 폼에서 떼어 내려고 넘기는, 없는 폼의 id.
 * 저장이 실패하면 React 가 폼을 초기화하는데, 폼에 속한 Radix 선택 칸은 그때 창을 연 때의 값으로 되돌아간다.
 * 값은 숨은 입력이 보내므로 폼에 속하지 않아도 된다.
 */
const DETACHED_FORM = "payment-method-detached";

interface PaymentMethodFormFieldsProps {
  paymentMethod: PaymentMethodField;
  errors?: Record<string, string[] | undefined>;
}

/**
 * 지출의 결제수단 선택. 선택 칸은 늘 저장될 값을 보이고, 「새 결제수단」 은 값이 아니라 이름 칸을 여는 항목이다.
 * 바꾸지 않은 결제수단은 보내지 않아 창을 연 사이 다른 사람이 고친 값을 덮지 않는다.
 */
export function PaymentMethodFormFields({
  paymentMethod,
  errors,
}: PaymentMethodFormFieldsProps) {
  const { selectedUuid, changed, isNaming, newName, isAdding } = paymentMethod;

  const nameInputRef = useRef<HTMLInputElement>(null);

  function handleValueChange(value: string) {
    if (value === NEW) {
      paymentMethod.onStartNaming();
    } else {
      paymentMethod.onSelect(value === NONE ? null : value);
    }
  }

  /** 목록이 닫히면 포커스가 선택 칸으로 돌아간다. 새 이름을 적으려는 때는 이름 칸으로 보낸다 */
  function handleListClose(event: Event) {
    if (!nameInputRef.current) return;
    event.preventDefault();
    nameInputRef.current.focus();
  }

  function handleNameKeyDown(event: KeyboardEvent<HTMLInputElement>) {
    if (event.key !== "Enter") return;
    // 이름 칸의 Enter 가 거래를 저장하지 않게 한다. 한글 조합을 끝내는 Enter 로는 추가하지 않는다
    event.preventDefault();
    if (!event.nativeEvent.isComposing) void paymentMethod.onAdd();
  }

  return (
    <div className="space-y-2">
      <Label htmlFor="paymentMethodSelect">결제수단(선택)</Label>
      <Select form={DETACHED_FORM} value={selectedUuid ?? NONE} onValueChange={handleValueChange}>
        <SelectTrigger id="paymentMethodSelect" className="w-full min-w-0">
          <SelectValue />
        </SelectTrigger>
        <SelectContent
          className="max-w-(--radix-select-content-available-width) wrap-anywhere"
          onCloseAutoFocus={handleListClose}
        >
          <SelectItem value={NONE}>선택 안 함</SelectItem>
          {paymentMethod.options.map((method) => (
            <SelectItem key={method.uuid} value={method.uuid}>
              {method.name}
            </SelectItem>
          ))}
          <SelectItem value={NEW}>새 결제수단</SelectItem>
        </SelectContent>
      </Select>

      {isNaming && (
        <div className="flex gap-2">
          <Input
            ref={nameInputRef}
            aria-label="새 결제수단 이름"
            placeholder="예: 생활비 카드"
            maxLength={PAYMENT_METHOD_NAME_MAX_LENGTH}
            value={newName}
            disabled={isAdding}
            onChange={(e) => paymentMethod.onNewNameChange(e.target.value)}
            onKeyDown={handleNameKeyDown}
          />
          <Button
            type="button"
            variant="outline"
            aria-label="결제수단 추가"
            disabled={isAdding || !newName.trim()}
            onClick={() => void paymentMethod.onAdd()}
          >
            {isAdding ? "추가 중..." : "추가"}
          </Button>
        </div>
      )}

      {errors?.paymentMethodUuid && (
        <p className="text-sm text-expense">{errors.paymentMethodUuid[0]}</p>
      )}

      {changed && selectedUuid && (
        <input type="hidden" name="paymentMethodUuid" value={selectedUuid} />
      )}
      {changed && !selectedUuid && (
        <input type="hidden" name="clearPaymentMethod" value="true" />
      )}
    </div>
  );
}
