"use client";

import { EmptyState } from "@/components/empty/EmptyState";
import { Button } from "@/components/ui/button";
import { Card, CardContent } from "@/components/ui/card";
import type { PaymentMethod } from "@/types/payment-method";
import { Edit2, Plus, Trash2, WalletCards } from "lucide-react";
import { useState } from "react";
import { DeletePaymentMethodDialog } from "./DeletePaymentMethodDialog";
import { PaymentMethodNameDialog } from "./PaymentMethodNameDialog";

interface PaymentMethodsPageClientProps {
  paymentMethods: PaymentMethod[];
}

type DialogState =
  | { kind: "add" }
  | { kind: "rename"; paymentMethod: PaymentMethod }
  | { kind: "delete"; paymentMethod: PaymentMethod };

export function PaymentMethodsPageClient({
  paymentMethods,
}: PaymentMethodsPageClientProps) {
  const [dialog, setDialog] = useState<DialogState | null>(null);
  const close = () => setDialog(null);

  return (
    <>
      <div className="flex items-start justify-between gap-3 px-1 pt-3 md:pt-0">
        <div className="min-w-0">
          <h1 className="text-2xl font-bold text-fg">결제수단</h1>
          <p className="mt-1 text-sm text-fg-muted">
            지출을 어떤 카드나 계좌로 냈는지 적을 때 골라요
          </p>
        </div>
        <Button className="min-h-11 shrink-0" onClick={() => setDialog({ kind: "add" })}>
          <Plus className="size-4" />
          결제수단 추가
        </Button>
      </div>

      {paymentMethods.length === 0 ? (
        <EmptyState
          icon={WalletCards}
          title="등록된 결제수단이 없습니다"
          description="「결제수단 추가」 버튼으로 자주 쓰는 카드나 계좌를 등록해 보세요."
        />
      ) : (
        <Card>
          <CardContent className="px-3 py-1 md:px-6 md:py-2">
            <ul aria-label="결제수단 목록" className="divide-y divide-border">
              {paymentMethods.map((paymentMethod) => (
                <li
                  key={paymentMethod.uuid}
                  className="flex min-h-14 items-center gap-1 py-1"
                >
                  <span className="min-w-0 flex-1 wrap-anywhere text-[15px] font-medium text-fg">
                    {paymentMethod.name}
                  </span>
                  <Button
                    variant="ghost"
                    size="icon"
                    className="size-11"
                    aria-label={`${paymentMethod.name} 이름 변경`}
                    onClick={() => setDialog({ kind: "rename", paymentMethod })}
                  >
                    <Edit2 className="size-4" />
                  </Button>
                  <Button
                    variant="ghost"
                    size="icon"
                    className="size-11"
                    aria-label={`${paymentMethod.name} 삭제`}
                    onClick={() => setDialog({ kind: "delete", paymentMethod })}
                  >
                    <Trash2 className="size-4 text-expense" />
                  </Button>
                </li>
              ))}
            </ul>
          </CardContent>
        </Card>
      )}

      {(dialog?.kind === "add" || dialog?.kind === "rename") && (
        <PaymentMethodNameDialog
          paymentMethod={dialog.kind === "rename" ? dialog.paymentMethod : undefined}
          paymentMethods={paymentMethods}
          onClose={close}
        />
      )}
      {dialog?.kind === "delete" && (
        <DeletePaymentMethodDialog paymentMethod={dialog.paymentMethod} onClose={close} />
      )}
    </>
  );
}
