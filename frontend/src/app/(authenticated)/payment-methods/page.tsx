import { getSelectedFamilyAction } from "@/actions/family/get-selected-family-action";
import { getPaymentMethodsAction } from "@/actions/payment-method/get-payment-methods-action";
import { Card, CardContent } from "@/components/ui/card";
import { ErrorCode } from "@/lib/errors";
import { handleActionError } from "@/lib/server/action-result-handler";
import { redirect } from "next/navigation";
import { PaymentMethodsPageClient } from "./_components/PaymentMethodsPageClient";

export default async function PaymentMethodsPage() {
  const familyResult = await getSelectedFamilyAction();
  if (!familyResult.success || !familyResult.data) {
    redirect("/families/create");
  }

  const result = await getPaymentMethodsAction();
  if (!result.success) {
    // 세션 만료는 실패 화면으로 숨기지 않고 로그인으로 보낸다 (docs/flow.md 「로그인 만료」)
    const { code } = result.error;
    if (code === ErrorCode.UNAUTHORIZED || code === ErrorCode.SESSION_EXPIRED) {
      handleActionError(result);
    }
  }

  return (
    <div className="mx-auto max-w-2xl space-y-4 md:space-y-6 md:px-4 md:py-6">
      {result.success ? (
        // 열어 둔 창이 이전 가족의 결제수단을 들고 있지 않게 가족이 바뀌면 새로 만든다
        <PaymentMethodsPageClient key={familyResult.data} paymentMethods={result.data} />
      ) : (
        <Card>
          <CardContent className="py-6 md:py-8">
            <p className="text-center text-sm text-fg-muted">
              결제수단을 불러올 수 없습니다
            </p>
          </CardContent>
        </Card>
      )}
    </div>
  );
}
