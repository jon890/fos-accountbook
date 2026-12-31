"use client";

import { useRef } from "react";
import { AmountKeypad } from "@/components/expenses/forms/AmountKeypad";
import { cn } from "@/lib/client/utils";
import { useMediaQuery } from "@/hooks/useMediaQuery";
import type { TransactionType } from "@/types/transaction";

interface AmountInputProps {
  id?: string;
  value: number;
  onChange: (next: number) => void;
  disabled?: boolean;
  type?: TransactionType;
}

const MOBILE_CHIPS = [1000, 5000, 10000] as const;
const DESKTOP_ONLY_CHIP = 50000;

const promptByType: Record<TransactionType, string> = {
  expense: "얼마를 썼나요?",
  income: "얼마를 받았나요?",
  recurring: "얼마를 내나요?",
};

export function AmountInput({
  id,
  value,
  onChange,
  disabled,
  type = "expense",
}: AmountInputProps) {
  const inputRef = useRef<HTMLInputElement>(null);
  const isDesktop = useMediaQuery("(min-width: 768px)");

  const handleChipClick = (delta: number) => {
    onChange(Math.max(0, value + delta));
  };

  const handleDisplayClick = () => {
    if (isDesktop) {
      inputRef.current?.focus();
    }
  };

  const handleInputChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const raw = e.target.value;
    const parsed = parseInt(raw, 10);
    onChange(Math.max(0, isNaN(parsed) ? 0 : parsed));
  };

  const displayValue = value.toLocaleString("ko-KR");

  return (
    <div className="space-y-3 rounded-workspace border border-workspace-line bg-workspace-canvas p-4">
      {/* 라벨 */}
      <p className="workspace-kicker">{promptByType[type]}</p>

      {/* 금액 디스플레이 영역 */}
      <div
        className="flex items-baseline gap-1 cursor-text"
        onClick={handleDisplayClick}
      >
        {/* ₩ prefix */}
        <span className="num text-[24px] font-semibold leading-none text-workspace-muted md:text-[30px]">
          ₩
        </span>

        {/* 금액 표시 */}
        <span
          className={cn(
            "num",
            "text-[44px] font-bold leading-none text-workspace-ink md:text-[58px]",
            "overflow-hidden text-ellipsis whitespace-nowrap max-w-full",
            "[letter-spacing:-0.035em]"
          )}
          aria-live="polite"
          aria-label={`금액 ${displayValue}원`}
        >
          {displayValue}
        </span>

        {/* 직접 입력 hidden input */}
        <input
          id={id}
          ref={inputRef}
          type="number"
          inputMode={isDesktop ? "numeric" : "none"}
          value={value === 0 ? "" : value}
          onChange={handleInputChange}
          disabled={disabled}
          readOnly={!isDesktop}
          tabIndex={isDesktop ? undefined : -1}
          className="sr-only"
          aria-label="금액 직접 입력"
          min={0}
          // 소수로 기록된 금액도 고치지 않은 채 저장할 수 있게 한다
          step="any"
        />
      </div>

      {!isDesktop && (
        <AmountKeypad value={value} onChange={onChange} disabled={disabled} />
      )}

      {/* 빠른 추가 칩 row */}
      <div className="flex flex-wrap gap-2">
        {MOBILE_CHIPS.map((delta) => (
          <button
            key={delta}
            type="button"
            onClick={() => handleChipClick(delta)}
            disabled={disabled}
            className={cn(
              "inline-flex items-center justify-center",
              "rounded-workspace-control border border-workspace-line bg-workspace-surface",
              "min-h-11 px-3 text-sm font-medium text-[var(--color-fg)]",
              "transition-transform active:scale-95",
              "disabled:opacity-50 disabled:cursor-not-allowed"
            )}
          >
            +{delta.toLocaleString("ko-KR")}
          </button>
        ))}

        {/* 데스크톱 전용 칩 (+50,000) */}
        <button
          type="button"
          onClick={() => handleChipClick(DESKTOP_ONLY_CHIP)}
          disabled={disabled}
          className={cn(
            "hidden md:inline-flex items-center justify-center",
            "rounded-workspace-control border border-workspace-line bg-workspace-surface",
            "min-h-11 px-3 text-sm font-medium text-[var(--color-fg)]",
            "transition-transform active:scale-95",
            "disabled:opacity-50 disabled:cursor-not-allowed"
          )}
        >
          +{DESKTOP_ONLY_CHIP.toLocaleString("ko-KR")}
        </button>
      </div>
    </div>
  );
}
