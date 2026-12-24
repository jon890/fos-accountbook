"use client";

import { deletePaymentMethodAction } from "@/actions/payment-method/delete-payment-method-action";
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog";
import { useAppRouter } from "@/lib/client/navigation";
import type { PaymentMethod } from "@/types/payment-method";
import { useState, type MouseEvent } from "react";
import { toast } from "sonner";

interface DeletePaymentMethodDialogProps {
  paymentMethod: PaymentMethod;
  onClose: () => void;
}

export function DeletePaymentMethodDialog({
  paymentMethod,
  onClose,
}: DeletePaymentMethodDialogProps) {
  const router = useAppRouter();
  const [isDeleting, setIsDeleting] = useState(false);

  async function handleConfirm(event: MouseEvent) {
    // 기본 동작은 확인 즉시 닫으므로, 삭제가 끝날 때까지 열어 둔다
    event.preventDefault();
    setIsDeleting(true);
    try {
      const result = await deletePaymentMethodAction(paymentMethod.uuid);
      if (result.success) {
        toast.success("결제수단을 삭제했어요");
      } else {
        toast.error(result.error.message);
        router.refresh();
      }
    } catch {
      toast.error("결제수단 삭제에 실패했습니다");
      router.refresh();
    } finally {
      setIsDeleting(false);
      onClose();
    }
  }

  // 삭제하는 동안 닫고 다른 창을 열면 늦게 온 응답이 새 창을 닫는다. 응답을 받을 때까지 열어 둔다
  function handleOpenChange(open: boolean) {
    if (!open && !isDeleting) onClose();
  }

  return (
    <AlertDialog open onOpenChange={handleOpenChange}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>결제수단을 삭제할까요?</AlertDialogTitle>
          <AlertDialogDescription className="wrap-anywhere">
            「{paymentMethod.name}」 은 새 지출에서 고를 수 없어요. 지난 지출에는
            이름이 그대로 남아요.
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel disabled={isDeleting}>취소</AlertDialogCancel>
          <AlertDialogAction
            variant="destructive"
            disabled={isDeleting}
            onClick={handleConfirm}
          >
            {isDeleting ? "삭제 중..." : "삭제"}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}
