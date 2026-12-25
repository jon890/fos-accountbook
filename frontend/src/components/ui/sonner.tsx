"use client"

import { useTheme } from "next-themes"
import { Toaster as Sonner, ToasterProps } from "sonner"

/**
 * sonner 의 richColors 를 쓰지 않고 종류별 테두리 색을 토큰으로 정한다.
 * richColors 의 성공 색(초록)은 브랜드 색과 맞지 않고 수입 색과 비슷해 뜻이 헷갈린다.
 * 모든 종류를 한 색으로 하지도 않는다. 성공과 실패를 바로 구분할 수 없다.
 * sonner 가 읽는 CSS 변수 이름에 기대므로 sonner 를 올릴 때 색이 그대로인지 확인한다.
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
