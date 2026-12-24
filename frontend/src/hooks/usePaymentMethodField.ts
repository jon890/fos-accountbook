import { createPaymentMethodAction } from "@/actions/payment-method/create-payment-method-action";
import { getPaymentMethodsAction } from "@/actions/payment-method/get-payment-methods-action";
import { closeIfFamilyMismatch } from "@/components/transactions/dialogs/family-mismatch";
import type { PaymentMethod } from "@/types/payment-method";
import { useEffect, useRef, useState } from "react";
import { toast } from "sonner";

interface PaymentMethodValue {
  paymentMethodUuid?: string | null;
  paymentMethodName?: string | null;
}

interface UsePaymentMethodFieldOptions {
  /** 새 결제수단을 추가할 가족. 창이 거래를 저장할 가족과 같다 */
  familyUuid: string;
  /** 고치는 지출의 결제수단. 등록 창은 넘기지 않는다 */
  value?: PaymentMethodValue;
  /** 결제수단이 없는 종류의 수정 창은 목록을 부르지 않는다 */
  enabled?: boolean;
  /** 고른 결제수단이 삭제돼 저장을 거절당한 오류. 새로 오면 목록을 다시 받는다 */
  rejection?: string[];
  onFamilyMismatch: () => void;
}

export interface PaymentMethodField {
  /** 고를 수 있는 결제수단. 창을 열 때 달려 있던 것은 삭제됐어도 들어 있다 */
  options: PaymentMethod[];
  selectedUuid: string | null;
  /** 창을 열 때와 달라졌는지. 달라진 경우에만 서버로 보낸다 */
  changed: boolean;
  /** 새 결제수단의 이름 칸을 보이는지 */
  isNaming: boolean;
  newName: string;
  isAdding: boolean;
  onSelect: (uuid: string | null) => void;
  onStartNaming: () => void;
  onNewNameChange: (name: string) => void;
  onAdd: () => Promise<void>;
  reset: () => void;
}

/** 지출 등록과 수정 창의 결제수단. 창을 연 때의 값을 기준으로 바뀌었는지 본다. */
export function usePaymentMethodField({
  familyUuid,
  value,
  enabled = true,
  rejection,
  onFamilyMismatch,
}: UsePaymentMethodFieldOptions): PaymentMethodField {
  const [initial] = useState<PaymentMethod | null>(() =>
    value?.paymentMethodUuid && value.paymentMethodName
      ? { uuid: value.paymentMethodUuid, name: value.paymentMethodName }
      : null,
  );
  const [methods, setMethods] = useState<PaymentMethod[]>([]);
  const [selectedUuid, setSelectedUuid] = useState(initial?.uuid ?? null);
  const [isNaming, setIsNaming] = useState(false);
  const [newName, setNewName] = useState("");
  const [isAdding, setIsAdding] = useState(false);
  // 고르거나 추가할 때마다 올린다. 먼저 보낸 요청의 늦은 응답이 그 뒤의 선택을 덮지 않게 한다
  const selectionVersion = useRef(0);

  const initialUuid = initial?.uuid ?? null;

  useEffect(() => {
    if (!enabled) return;
    let cancelled = false;
    const requestedVersion = selectionVersion.current;
    getPaymentMethodsAction()
      .then((result) => {
        if (cancelled) return;
        if (result.success) {
          const listed = result.data;
          const isListed = ({ uuid }: PaymentMethod) => listed.some((method) => method.uuid === uuid);
          if (selectionVersion.current !== requestedVersion) {
            // 받는 사이 추가한 것은 이 목록에 없을 수 있다
            setMethods((current) => [...listed, ...current.filter((method) => !isListed(method))]);
            return;
          }
          setMethods(listed);
          setSelectedUuid((current) =>
            listed.some((method) => method.uuid === current) ? current : initialUuid,
          );
        } else {
          toast.error(result.error.message);
        }
      })
      .catch(() => {
        if (!cancelled) toast.error("결제수단을 불러오는데 실패했습니다");
      });
    return () => {
      cancelled = true;
    };
  }, [enabled, initialUuid, rejection]);

  const isInitialListed = methods.some((method) => method.uuid === initialUuid);
  const options = initial && !isInitialListed ? [...methods, initial] : methods;

  function select(uuid: string | null) {
    selectionVersion.current += 1;
    setSelectedUuid(uuid);
    setIsNaming(false);
    setNewName("");
  }

  async function add() {
    if (isAdding || !newName.trim()) return;

    const requestedVersion = selectionVersion.current;
    setIsAdding(true);
    try {
      const result = await createPaymentMethodAction(newName, familyUuid);
      if (result.success) {
        const { uuid, name } = result.data;
        setMethods((current) => [
          ...current.filter((method) => method.uuid !== uuid),
          { uuid, name },
        ]);
        if (selectionVersion.current === requestedVersion) {
          select(uuid);
        } else {
          selectionVersion.current += 1;
        }
      } else if (!closeIfFamilyMismatch(result.error, onFamilyMismatch)) {
        toast.error(result.error.message);
      }
    } catch {
      toast.error("결제수단 추가에 실패했습니다");
    } finally {
      setIsAdding(false);
    }
  }

  return {
    options,
    selectedUuid,
    changed: selectedUuid !== initialUuid,
    isNaming,
    newName,
    isAdding,
    onSelect: select,
    onStartNaming: () => setIsNaming(true),
    onNewNameChange: setNewName,
    onAdd: add,
    reset: () => select(initialUuid),
  };
}
