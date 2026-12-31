"use client";

import {
  TransactionsTabs,
  type TabType,
} from "@/app/(authenticated)/transactions/_components/TransactionsTabs";
import { FilterChips } from "@/app/(authenticated)/transactions/_components/FilterChips";
import { FilterSheet } from "@/app/(authenticated)/transactions/_components/FilterSheet";
import { SearchBar } from "@/app/(authenticated)/transactions/_components/SearchBar";
import type { CategoryResponse } from "@/types/category";
import type { PaymentMethod } from "@/types/payment-method";
import { useNavigationPending } from "@/lib/client/navigation";
import { ReactNode } from "react";

interface TransactionsPageClientProps {
  categories: CategoryResponse[];
  /** 지출 탭에서만 온다 */
  paymentMethods?: PaymentMethod[];
  activeTab: TabType;
  searchParams: {
    categoryId?: string;
    paymentMethodId?: string;
    startDate?: string;
    endDate?: string;
    page?: string;
    limit?: string;
    q?: string;
    amountMin?: string;
    amountMax?: string;
  };
  expenseListContent: ReactNode;
  incomeListContent: ReactNode;
  recurringListContent: ReactNode;
  installmentListContent: ReactNode;
}

export function TransactionsPageClient({
  categories,
  paymentMethods,
  activeTab,
  searchParams,
  expenseListContent,
  incomeListContent,
  recurringListContent,
  installmentListContent,
}: TransactionsPageClientProps) {
  const isNavigationPending = useNavigationPending();

  return (
    <div data-workspace-view={activeTab === "recurring" ? "recurring" : activeTab === "installments" ? "installments" : "transactions"} className="space-y-5 md:space-y-6">
      <div>
        <p className="workspace-kicker mb-1">가계부 · 거래 기록</p>
        <h1 className="workspace-page-title">{activeTab === "recurring" ? "정기 등록" : activeTab === "installments" ? "할부 관리" : "거래 내역"}</h1>
        <p className="mt-1 text-sm text-workspace-muted">{activeTab === "recurring" ? "반복되는 지출과 수입을 모아 관리해요" : activeTab === "installments" ? "남은 할부와 이번 달 납부액을 확인해요" : "날짜별 기록과 실부담액을 확인해요"}</p>
      </div>
      <fieldset disabled={isNavigationPending} className="min-w-0">
        <TransactionsTabs activeTab={activeTab} />
      </fieldset>

      {/* 필터 + 검색 (지출, 수입 탭에서만 보임) */}
      {(activeTab === "expenses" || activeTab === "incomes") && (
        <div className="workspace-panel flex min-w-0 items-start gap-3 p-3 md:p-4">
          <fieldset disabled={isNavigationPending} className="flex-1 min-w-0">
            {/* 폭 판정을 JS 로 하면 서버 렌더가 모바일로 그려져 데스크톱 첫 화면에 「필터」 버튼이 잠깐 뜬다.
                둘 다 그리고 CSS 로 하나만 보인다. */}
            <div className="hidden md:block">
              <FilterChips
                categories={categories}
                paymentMethods={paymentMethods}
                defaultStartDate={searchParams.startDate}
                defaultEndDate={searchParams.endDate}
              />
            </div>
            <div className="md:hidden">
              <FilterSheet
                categories={categories}
                paymentMethods={paymentMethods}
                categoryType={activeTab === "incomes" ? "INCOME" : "EXPENSE"}
                defaultStartDate={searchParams.startDate}
                defaultEndDate={searchParams.endDate}
              />
            </div>
          </fieldset>
          {/* 모바일: 검색 아이콘, 데스크톱: 240px 검색 input. 대기 중에도 입력을 받는다 */}
          <div className="shrink-0 pt-0.5">
            <SearchBar />
          </div>
        </div>
      )}

      {/* 내역 목록 */}
      <div
        aria-busy={isNavigationPending}
        className={`transition-opacity ${isNavigationPending ? "pointer-events-none opacity-60" : ""}`}
      >
        {
          {
            expenses: expenseListContent,
            incomes: incomeListContent,
            recurring: recurringListContent,
            installments: installmentListContent,
          }[activeTab]
        }
      </div>
    </div>
  );
}
