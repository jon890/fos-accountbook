"use client";

import { createPaymentMethodAction } from "@/actions/payment-method/create-payment-method-action";
import { updatePaymentMethodAction } from "@/actions/payment-method/update-payment-method-action";
import { useFamilyAtOpen } from "@/components/families/screen-family";
import { closeIfFamilyMismatch } from "@/components/transactions/dialogs/family-mismatch";
import { Button } from "@/components/ui/button";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetHeader,
  SheetTitle,
} from "@/components/ui/sheet";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import { useAppRouter } from "@/lib/client/navigation";
import { ErrorCode } from "@/lib/errors/error-code";
import { PAYMENT_METHOD_NAME_MAX_LENGTH } from "@/lib/schemas/payment-method";
import type { PaymentMethod } from "@/types/payment-method";
import { useState, type FormEvent } from "react";
import { toast } from "sonner";

interface PaymentMethodNameDialogProps {
  /** 있으면 이름 변경, 없으면 추가 */
  paymentMethod?: PaymentMethod;
  /** 지금 보이는 목록. 추가한 이름이 이미 있던 것인지 알릴 때 쓴다 */
  paymentMethods: PaymentMethod[];
  onClose: () => void;
}

/** 열 때만 만든다. 닫으면 입력이 함께 사라진다 */
export function PaymentMethodNameDialog({
  paymentMethod,
  paymentMethods,
  onClose,
}: PaymentMethodNameDialogProps) {
  const isDesktop = useMediaQuery("(min-width: 768px)");
  const router = useAppRouter();
  const familyAtOpen = useFamilyAtOpen();
  const [name, setName] = useState(paymentMethod?.name ?? "");
  const [isSaving, setIsSaving] = useState(false);

  async function add() {
    const result = await createPaymentMethodAction(name, familyAtOpen);
    if (!result.success) return result.error;

    const { uuid, name: addedName } = result.data;
    const isListed = paymentMethods.some((method) => method.uuid === uuid);
    toast.success(
      isListed ? `이미 있는 결제수단이에요: ${addedName}` : "결제수단을 추가했어요",
    );
    return null;
  }

  async function rename(target: PaymentMethod) {
    const result = await updatePaymentMethodAction(target.uuid, name, familyAtOpen);
    if (!result.success) return result.error;

    toast.success("결제수단 이름을 바꿨어요");
    return null;
  }

  async function handleSubmit(event: FormEvent) {
    event.preventDefault();
    setIsSaving(true);
    try {
      const error = await (paymentMethod ? rename(paymentMethod) : add());
      if (!error) {
        onClose();
      } else if (!closeIfFamilyMismatch(error, onClose)) {
        toast.error(error.message);
        if (error.code === ErrorCode.PAYMENT_METHOD_NOT_FOUND) {
          // 다른 사람이 먼저 삭제했다. 고칠 대상이 없으므로 닫고 목록을 새로 받는다
          onClose();
          router.refresh();
        }
      }
    } catch {
      toast.error(
        paymentMethod ? "결제수단 이름을 바꾸지 못했습니다" : "결제수단 추가에 실패했습니다",
      );
    } finally {
      setIsSaving(false);
    }
  }

  const title = paymentMethod ? "결제수단 이름 변경" : "결제수단 추가";
  const description = paymentMethod
    ? "지난 지출에도 새 이름이 보여요"
    : "가족이 함께 쓰는 목록에 더해요";
  // 저장하는 동안 닫고 다른 창을 열면 늦게 온 응답이 새 창을 닫는다. 응답을 받을 때까지 열어 둔다
  const handleOpenChange = (open: boolean) => {
    if (!open && !isSaving) onClose();
  };

  const form = (
    <form onSubmit={handleSubmit} className="space-y-4">
      <div className="space-y-2">
        <Label htmlFor="payment-method-name">이름</Label>
        <Input
          id="payment-method-name"
          value={name}
          maxLength={PAYMENT_METHOD_NAME_MAX_LENGTH}
          placeholder="예: 생활비 카드"
          disabled={isSaving}
          onChange={(e) => setName(e.target.value)}
        />
      </div>
      <div className="flex gap-2">
        <Button
          type="button"
          variant="outline"
          className="min-h-11 flex-1"
          disabled={isSaving}
          onClick={onClose}
        >
          취소
        </Button>
        <Button
          type="submit"
          className="min-h-11 flex-1"
          disabled={isSaving || !name.trim()}
        >
          {isSaving ? "저장 중..." : "저장"}
        </Button>
      </div>
    </form>
  );

  if (isDesktop) {
    return (
      <Dialog open onOpenChange={handleOpenChange}>
        <DialogContent className="max-w-md">
          <DialogHeader>
            <DialogTitle>{title}</DialogTitle>
            <DialogDescription>{description}</DialogDescription>
          </DialogHeader>
          {form}
        </DialogContent>
      </Dialog>
    );
  }

  return (
    <Sheet open onOpenChange={handleOpenChange}>
      <SheetContent side="bottom" className="bg-bg-elev">
        <SheetHeader>
          <SheetTitle>{title}</SheetTitle>
          <SheetDescription>{description}</SheetDescription>
        </SheetHeader>
        <div className="px-4 pb-4">{form}</div>
      </SheetContent>
    </Sheet>
  );
}
