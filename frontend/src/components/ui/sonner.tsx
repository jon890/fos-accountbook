"use client"

import { useTheme } from "next-themes"
import { Toaster as Sonner, ToasterProps } from "sonner"

/**
 * richColors 를 켜지 않는다. 기본 성공 색(초록)이 브랜드 색과 맞지 않고 수입 색과 비슷해 뜻이 헷갈린다.
 * sonner 2.0.8 은 아래 --success-*, --error-*, --warning-*, --info-* 를 richColors 를 켰을 때만 읽는다.
 * 그래서 지금은 모든 종류가 --normal-* 색으로 보이고, 종류는 아이콘으로만 구분된다.
 */
const Toaster = ({ ...props }: ToasterProps) => {
  const { resolvedTheme = "system" } = useTheme()

  return (
    <Sonner
      theme={resolvedTheme as ToasterProps["theme"]}
      className="toaster group"
      style={
        {
          "--normal-bg": "var(--color-bg-elev)",
          "--normal-text": "var(--color-fg)",
          "--normal-border": "var(--color-border)",
          "--success-bg": "var(--color-bg-elev)",
          "--success-text": "var(--color-fg)",
          "--success-border": "var(--color-brand-500)",
          "--error-bg": "var(--color-bg-elev)",
          "--error-text": "var(--color-fg)",
          "--error-border": "var(--color-expense)",
          "--warning-bg": "var(--color-bg-elev)",
          "--warning-text": "var(--color-fg)",
          "--warning-border": "var(--color-warning)",
          "--info-bg": "var(--color-bg-elev)",
          "--info-text": "var(--color-fg)",
          "--info-border": "var(--color-brand-400)",
        } as React.CSSProperties
      }
      {...props}
    />
  )
}

export { Toaster }
