"use client";

import { cn } from "@/lib/client/utils";
import { useTimeZone } from "@/lib/client/timezone-context";
import type { CategoryResponse } from "@/types/category";
import type { PaymentMethod } from "@/types/payment-method";
import { useSearchParams } from "next/navigation";
import { useAppRouter, useNavigationPending } from "@/lib/client/navigation";
import { useState } from "react";
import { toast } from "sonner";
import {
  ALL_PAYMENT_METHODS,
  readFilterDraft,
  resolveQuickRange,
  validateDateRange,
  type QuickRange,
} from "@/app/(authenticated)/transactions/_components/filter-state";
import { AmountRangeFilter } from "@/app/(authenticated)/transactions/_components/AmountRangeFilter";
import { ChevronDown, CalendarDays, X } from "lucide-react";
import { Input } from "@/components/ui/input";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";

interface FilterChipsProps {
  categories: CategoryResponse[];
  /** 지출 탭에서만 넘긴다. 없으면 결제수단 필터를 보이지 않는다 */
  paymentMethods?: PaymentMethod[];
  defaultStartDate?: string;
  defaultEndDate?: string;
}

const chipBase =
  "flex items-center gap-1 border px-3 py-1.5 text-xs font-medium transition-all whitespace-nowrap shrink-0 rounded-full md:rounded-md";

const chipDefault = "border-border bg-bg-elev text-fg-muted hover:text-fg";
const chipActive = "border-brand-300 bg-brand-50 text-brand-700";

export function FilterChips({
  categories,
  paymentMethods,
  defaultStartDate,
  defaultEndDate,
}: FilterChipsProps) {
  const router = useAppRouter();
  const isNavigationPending = useNavigationPending();
  const searchParams = useSearchParams();
  const { timezone } = useTimeZone();

  // 기간 이름과 날짜는 주소에서 구한다. 뒤로 가기나 다른 화면의 링크로 들어와도 실제 조회 기간과 맞는다
  const current = readFilterDraft(searchParams, timezone, {
    startDate: defaultStartDate,
    endDate: defaultEndDate,
  });
  const activeRange = current.range;
  const [showDatePanel, setShowDatePanel] = useState(false);
  // 적용하기 전까지 고친 값만 담는다 (common-pitfalls CODE-8)
  const [customDraft, setCustomDraft] = useState<{
    startDate?: string;
    endDate?: string;
  }>({});
  const customStart = customDraft.startDate ?? current.startDate;
  const customEnd = customDraft.endDate ?? current.endDate;

  const selectedCategory = searchParams.get("categoryId") || "all";
  const hasActiveCategory = selectedCategory !== "all";
  const selectedCategoryObj = categories.find((c) => c.uuid === selectedCategory);

  const selectedPaymentMethod = current.paymentMethodId;
  const hasActivePaymentMethod = selectedPaymentMethod !== ALL_PAYMENT_METHODS;
  // 고른 뒤에 삭제한 결제수단은 목록에 없다. 주소에는 남아 있으므로 해제할 수 있게 보인다
  const selectedPaymentMethodName =
    paymentMethods?.find((method) => method.uuid === selectedPaymentMethod)?.name ??
    "선택한 결제수단";

  const navigate = (overrides: Record<string, string | null>) => {
    if (isNavigationPending) {
      return;
    }

    const params = new URLSearchParams(searchParams.toString());
    for (const [key, value] of Object.entries(overrides)) {
      if (value === null) {
        params.delete(key);
      } else {
        params.set(key, value);
      }
    }
    params.delete("limit");
    router.push(`/transactions?${params.toString()}`);
  };

  const applyQuickRange = (range: Exclude<QuickRange, "custom">) => {
    setShowDatePanel(false);
    setCustomDraft({});
    const { startDate, endDate } = resolveQuickRange(range, timezone);
    navigate({ startDate, endDate });
  };

  const applyCustomDate = () => {
    const dateError = validateDateRange(customStart, customEnd);
    if (dateError) {
      toast.error(dateError);
      return;
    }
    setShowDatePanel(false);
    setCustomDraft({});
    navigate({ startDate: customStart, endDate: customEnd });
  };

  const handleCategoryChange = (value: string) => {
    navigate({ categoryId: value === "all" ? null : value });
  };

  const clearCategory = () => navigate({ categoryId: null });

  const RANGE_LABELS: Record<QuickRange, string> = {
    thisMonth: "이번달",
    "3months": "3개월",
    "1year": "1년",
    custom: "직접 설정",
  };

  return (
    <div className="space-y-2.5">
      <div
        role="group"
        aria-label="거래 내역 필터"
        className="flex items-center gap-2 overflow-x-auto no-scrollbar pb-0.5"
      >
        {/* 기간 chip */}
        <button
          onClick={() => setShowDatePanel((v) => !v)}
          disabled={isNavigationPending}
          aria-expanded={showDatePanel}
          aria-controls="filter-date-panel"
          aria-label="기간 필터 선택"
          className={cn(chipBase, activeRange !== "thisMonth" || showDatePanel ? chipActive : chipDefault)}
        >
          <CalendarDays size={13} aria-hidden="true" />
          {RANGE_LABELS[activeRange]}
          <ChevronDown size={13} aria-hidden="true" />
        </button>

        {/* 기간 빠른 선택 chips */}
        <button
          onClick={() => applyQuickRange("thisMonth")}
          disabled={isNavigationPending}
          aria-pressed={activeRange === "thisMonth"}
          aria-label="이번달"
          className={cn(chipBase, activeRange === "thisMonth" ? chipActive : chipDefault)}
        >
          이번달
        </button>
        <button
          onClick={() => applyQuickRange("3months")}
          disabled={isNavigationPending}
          aria-pressed={activeRange === "3months"}
          aria-label="3개월"
          className={cn(chipBase, activeRange === "3months" ? chipActive : chipDefault)}
        >
          3개월
        </button>
        <button
          onClick={() => applyQuickRange("1year")}
          disabled={isNavigationPending}
          aria-pressed={activeRange === "1year"}
          aria-label="1년"
          className={cn(chipBase, activeRange === "1year" ? chipActive : chipDefault)}
        >
          1년
        </button>

        {/* 구분선 */}
        <div className="w-px h-5 bg-border shrink-0" aria-hidden="true" />

        {/* 카테고리 chip */}
        {hasActiveCategory ? (
          <button
            onClick={clearCategory}
            disabled={isNavigationPending}
            aria-label={`${selectedCategoryObj?.name} 카테고리 필터 해제`}
            className={cn(chipBase, chipActive)}
          >
            {selectedCategoryObj?.icon} {selectedCategoryObj?.name}
            <X size={13} aria-hidden="true" />
          </button>
        ) : (
          <Select value={selectedCategory} onValueChange={handleCategoryChange}>
            <SelectTrigger
              disabled={isNavigationPending}
              className={cn(
                "h-auto text-xs shadow-none shrink-0 min-w-[120px]",
                "border-border bg-bg-elev text-fg-muted",
                "rounded-full md:rounded-md px-3 py-1.5 gap-1"
              )}
              aria-label="카테고리 필터 선택"
            >
              <SelectValue placeholder="카테고리" />
            </SelectTrigger>
            <SelectContent>
              <SelectItem value="all">전체 카테고리</SelectItem>
              {categories.map((cat) => (
                <SelectItem key={cat.uuid} value={cat.uuid}>
                  <div className="flex items-center gap-2">
                    <span>{cat.icon}</span>
                    <span>{cat.name}</span>
                  </div>
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        )}

        {/* 결제수단 chip */}
        {paymentMethods && hasActivePaymentMethod && (
          <button
            onClick={() => navigate({ paymentMethodId: null })}
            disabled={isNavigationPending}
            aria-label={`${selectedPaymentMethodName} 결제수단 필터 해제`}
            className={cn(chipBase, chipActive)}
          >
            <span className="max-w-40 truncate">{selectedPaymentMethodName}</span>
            <X size={13} aria-hidden="true" />
          </button>
        )}
        {paymentMethods && !hasActivePaymentMethod && (
          <Select
            value={selectedPaymentMethod}
            onValueChange={(value) =>
              navigate({ paymentMethodId: value === ALL_PAYMENT_METHODS ? null : value })
            }
          >
            <SelectTrigger
              disabled={isNavigationPending}
              className={cn(
                "h-auto text-xs shadow-none shrink-0 min-w-[120px]",
                "border-border bg-bg-elev text-fg-muted",
                "rounded-full md:rounded-md px-3 py-1.5 gap-1"
              )}
              aria-label="결제수단 필터 선택"
            >
              <SelectValue placeholder="결제수단" />
            </SelectTrigger>
            <SelectContent className="max-w-(--radix-select-content-available-width) wrap-anywhere">
              <SelectItem value={ALL_PAYMENT_METHODS}>전체 결제수단</SelectItem>
              {paymentMethods.map((method) => (
                <SelectItem key={method.uuid} value={method.uuid}>
                  {method.name}
                </SelectItem>
              ))}
            </SelectContent>
          </Select>
        )}

        {/* 금액 범위 필터 */}
        <AmountRangeFilter />
      </div>

      {/* 날짜 직접 입력 패널 */}
      {showDatePanel && (
        <div
          id="filter-date-panel"
          className="flex items-center gap-2 p-3 bg-bg-muted rounded-xl border border-border"
        >
          <Input
            type="date"
            disabled={isNavigationPending}
            value={customStart}
            onChange={(e) => {
              const { value } = e.target;
              setCustomDraft((draft) => ({ ...draft, startDate: value }));
            }}
            aria-label="시작일"
            className="h-8 text-xs flex-1 min-w-0"
          />
          <span className="text-fg-muted text-xs shrink-0" aria-hidden="true">-</span>
          <Input
            type="date"
            disabled={isNavigationPending}
            value={customEnd}
            onChange={(e) => {
              const { value } = e.target;
              setCustomDraft((draft) => ({ ...draft, endDate: value }));
            }}
            aria-label="종료일"
            className="h-8 text-xs flex-1 min-w-0"
          />
          <button
            onClick={applyCustomDate}
            disabled={isNavigationPending}
            aria-label="날짜 범위 적용"
            className="px-3 py-1.5 rounded-lg bg-fg text-bg text-xs font-semibold hover:opacity-90 transition-opacity shrink-0"
          >
            적용
          </button>
        </div>
      )}
    </div>
  );
}
