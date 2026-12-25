/**
 * Transactions Page - 내역 페이지 (지출/수입)
 * 탭으로 지출과 수입을 구분하여 표시
 */

import { LoadingSpinner } from "@/components/common/LoadingSpinner";
import { ExpenseList } from "@/components/expenses/list/ExpenseList";
import { ExpenseSummaryWrapper } from "@/components/expenses/summary/ExpenseSummaryWrapper";
import { IncomeList } from "@/components/incomes/list/IncomeList";
import { InstallmentList } from "@/components/installment/InstallmentList";
import { RecurringExpenseList } from "@/components/recurring-expense/RecurringExpenseList";
import { RecurringIncomeList } from "@/components/recurring-income/RecurringIncomeList";
import { RecurringKindTabs } from "./_components/RecurringKindTabs";
import { TransactionsPageClient } from "./_components/TransactionsPageClient";
import { Card, CardContent } from "@/components/ui/card";
import type { CategoryResponse } from "@/types/category";
import { redirect } from "next/navigation";
import { Suspense } from "react";
import { getRecurringExpensesAction } from "@/actions/recurring-expense";
import { getRecurringIncomesAction } from "@/actions/recurring-income";
import { getInstallmentsAction } from "@/actions/installment/get-installments-action";
import { getSelectedFamilyAction } from "@/actions/family/get-selected-family-action";
import { getFamilyMembersAction } from "@/actions/family/get-family-members-action";
import { getFamilyCategoriesAction } from "@/actions/category/get-categories-action";
import { getPaymentMethodsAction } from "@/actions/payment-method/get-payment-methods-action";
import { getMonthRange } from "@/lib/utils/date-timezone";
import { parseListLimit } from "@/lib/utils/list-limit";
import { getCachedSession } from "@/lib/server/cache";
import { getActionDataOrDefault, handleActionError } from "@/lib/server/action-result-handler";
import { ErrorCode, type ActionResult } from "@/lib/errors";

// 쿠키를 사용하므로 동적 렌더링 필요
export const dynamic = "force-dynamic";

interface SearchParams {
  tab?: string | string[];
  kind?: string | string[];
  categoryId?: string;
  paymentMethodId?: string;
  startDate?: string;
  endDate?: string;
  limit?: string;
  q?: string;
  amountMin?: string;
  amountMax?: string;
}

interface TransactionsPageProps {
  searchParams: Promise<SearchParams>;
}

export default async function TransactionsPage({
  searchParams,
}: TransactionsPageProps) {
  const resolvedSearchParams = await searchParams;

  // URL에서 받은 탭은 허용한 값만 사용하고 나머지는 지출로 처리한다.
  const requestedTab = resolvedSearchParams.tab;
  const isSupportedTab =
    requestedTab === "expenses" ||
    requestedTab === "incomes" ||
    requestedTab === "recurring" ||
    requestedTab === "installments";
  const activeTab = isSupportedTab ? requestedTab : "expenses";

  // 로그인 때 세션에 저장한 시간대 사용
  const session = await getCachedSession();
  const timezone = session?.user?.profile?.timezone ?? "Asia/Seoul";

  // 시간대 기준으로 현재 달의 시작일과 종료일 계산
  const { startDate: defaultStartDate, endDate: defaultEndDate } =
    getMonthRange(timezone);

  // 쿼리 파라미터가 없으면 기본값 사용
  const startDate = resolvedSearchParams.startDate || defaultStartDate;
  const endDate = resolvedSearchParams.endDate || defaultEndDate;

  // 선택된 가족 UUID 조회
  const familyResult = await getSelectedFamilyAction();
  if (!familyResult.success || !familyResult.data) {
    redirect("/families/create");
  }
  const familyUuid = familyResult.data;

  const shouldFetchMembers = activeTab === "expenses" || activeTab === "incomes";
  const membersPromise = shouldFetchMembers
    ? getFamilyMembersAction()
    : Promise.resolve(null);
  const categoriesPromise = getFamilyCategoriesAction(familyUuid);

  // 결제수단은 지출에만 있다
  const paymentMethodsPromise =
    activeTab === "expenses" ? getPaymentMethodsAction() : Promise.resolve(null);

  const [membersResult, categoriesResult, paymentMethodsResult] = await Promise.all([
    membersPromise,
    categoriesPromise,
    paymentMethodsPromise,
  ]);

  const members = membersResult
    ? getActionDataOrDefault(membersResult, [])
    : [];

  const paymentMethods = paymentMethodsResult
    ? getActionDataOrDefault(paymentMethodsResult, [])
    : undefined;

  // 카테고리 목록 조회
  const categories: CategoryResponse[] = categoriesResult.success
    ? categoriesResult.data
    : [];

  const limit = parseListLimit(resolvedSearchParams.limit);

  // 정기 등록의 달 상태는 백엔드가 한국 시간 기준으로 판정한다(ADR-B21). 조회 월을 고르지 않았으면 서울 기준 이번 달이다.
  const currentRecurringMonth = getMonthRange("Asia/Seoul").startDate.slice(0, 7);
  const recurringMonth =
    resolvedSearchParams.startDate?.slice(0, 7) || currentRecurringMonth;
  const recurringKind = resolvedSearchParams.kind === "income" ? "income" : "expense";

  return (
    <TransactionsPageClient
      categories={categories}
      paymentMethods={paymentMethods}
      activeTab={activeTab}
      searchParams={{
        ...resolvedSearchParams,
        startDate,
        endDate,
      }}
      expenseListContent={
        activeTab === "expenses" ? (
          <div className="space-y-4 md:space-y-6">
            {/* 카테고리별 지출 요약. 결제수단을 반영하지 않아 거르는 동안 보이면 목록과 합계가 다르다 */}
            {!resolvedSearchParams.paymentMethodId && (
              <Suspense
                fallback={
                  <Card className="w-full border-0 bg-bg-elev backdrop-blur-sm shadow-xl">
                    <CardContent className="flex justify-center items-center min-h-[200px] py-8 md:py-8">
                      <LoadingSpinner />
                    </CardContent>
                  </Card>
                }
              >
                <ExpenseSummaryWrapper
                  familyId={familyUuid}
                  categoryId={resolvedSearchParams.categoryId}
                  startDate={startDate}
                  endDate={endDate}
                />
              </Suspense>
            )}

            {/* 지출 목록 */}
            <Suspense
              fallback={
                <Card className="w-full">
                  <CardContent className="flex justify-center items-center min-h-[400px] py-12 md:py-12">
                    <LoadingSpinner />
                  </CardContent>
                </Card>
              }
            >
              <ExpenseList
                familyId={familyUuid}
                categories={categories}
                members={members}
                categoryId={resolvedSearchParams.categoryId}
                paymentMethodId={resolvedSearchParams.paymentMethodId}
                startDate={startDate}
                endDate={endDate}
                limit={limit}
                q={resolvedSearchParams.q}
                amountMin={resolvedSearchParams.amountMin}
                amountMax={resolvedSearchParams.amountMax}
              />
            </Suspense>
          </div>
        ) : null
      }
      incomeListContent={
        activeTab === "incomes" ? (
          <Suspense
            fallback={
              <Card className="w-full">
                <CardContent className="flex justify-center items-center min-h-[400px] py-12 md:py-12">
                  <LoadingSpinner />
                </CardContent>
              </Card>
            }
          >
            <IncomeList
              familyId={familyUuid}
              members={members}
              categoryId={resolvedSearchParams.categoryId}
              startDate={startDate}
              endDate={endDate}
              limit={limit}
              q={resolvedSearchParams.q}
              amountMin={resolvedSearchParams.amountMin}
              amountMax={resolvedSearchParams.amountMax}
            />
          </Suspense>
        ) : null
      }
      recurringListContent={
        activeTab === "recurring" ? (
          <Suspense
            fallback={
              <Card className="w-full">
                <CardContent className="flex justify-center items-center min-h-[400px] py-12 md:py-12">
                  <LoadingSpinner />
                </CardContent>
              </Card>
            }
          >
            <div className="space-y-3 md:space-y-4">
              <RecurringKindTabs activeKind={recurringKind} />
              {recurringKind === "income" ? (
                <RecurringIncomeListWrapper month={recurringMonth} />
              ) : (
                <RecurringExpenseListWrapper
                  month={recurringMonth}
                  isCurrentMonth={recurringMonth === currentRecurringMonth}
                />
              )}
            </div>
          </Suspense>
        ) : null
      }
      installmentListContent={
        activeTab === "installments" ? (
          <Suspense
            fallback={
              <Card className="w-full">
                <CardContent className="flex justify-center items-center min-h-[400px] py-12 md:py-12">
                  <LoadingSpinner />
                </CardContent>
              </Card>
            }
          >
            <InstallmentListWrapper
              // 백엔드의 「이번 달」 은 Asia/Seoul 기준이라(ADR-B21) 사용자 시간대가 아닌 서울 기준 월을 쓴다
              defaultStartMonth={getMonthRange("Asia/Seoul").startDate.slice(0, 7)}
            />
          </Suspense>
        ) : null
      }
    />
  );
}

/** 세션 만료는 목록의 실패 화면으로 숨기지 않고 로그인으로 보낸다 (docs/flow.md 「로그인 만료」) */
function redirectIfSessionExpired<T>(result: Extract<ActionResult<T>, { success: false }>) {
  if (result.error.code === ErrorCode.UNAUTHORIZED || result.error.code === ErrorCode.SESSION_EXPIRED) {
    handleActionError(result);
  }
}

async function RecurringExpenseListWrapper({
  month,
  isCurrentMonth,
}: {
  month: string;
  isCurrentMonth: boolean;
}) {
  const result = await getRecurringExpensesAction(month);

  if (!result.success) {
    redirectIfSessionExpired(result);
    return (
      <Card className="w-full">
        <CardContent className="flex justify-center items-center min-h-[200px] py-8 md:py-8">
          <p className="text-fg-muted text-sm">고정지출을 불러올 수 없습니다</p>
        </CardContent>
      </Card>
    );
  }

  return (
    <RecurringExpenseList data={result.data} month={month} isCurrentMonth={isCurrentMonth} />
  );
}

async function RecurringIncomeListWrapper({ month }: { month: string }) {
  const result = await getRecurringIncomesAction(month);

  if (!result.success) {
    redirectIfSessionExpired(result);
    return (
      <Card className="w-full">
        <CardContent className="flex justify-center items-center min-h-[200px] py-8 md:py-8">
          <p className="text-fg-muted text-sm">정기 수입을 불러올 수 없습니다</p>
        </CardContent>
      </Card>
    );
  }

  return <RecurringIncomeList data={result.data} month={month} />;
}

async function InstallmentListWrapper({
  defaultStartMonth,
}: {
  defaultStartMonth: string;
}) {
  const result = await getInstallmentsAction();

  if (!result.success) {
    redirectIfSessionExpired(result);
    return (
      <Card className="w-full">
        <CardContent className="flex justify-center items-center min-h-[200px] py-8 md:py-8">
          <p className="text-fg-muted text-sm">할부를 불러올 수 없습니다</p>
        </CardContent>
      </Card>
    );
  }

  return (
    <InstallmentList
      items={result.data}
      defaultStartMonth={defaultStartMonth}
    />
  );
}
