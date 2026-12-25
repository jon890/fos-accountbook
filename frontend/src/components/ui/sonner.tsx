"use client"

import { useTheme } from "next-themes"
import { Toaster as Sonner, ToasterProps } from "sonner"

/**
 * richColors 를 켜지 않는다. 기본 성공 색(초록)이 브랜드 색과 맞지 않고 수입 색과 비슷해 뜻이 헷갈린다.
 * 대신 바탕과 글자는 모든 종류가 같은 토큰을 쓰고, 테두리만 종류별 토큰으로 바꾼다.
 * sonner 의 스타일은 레이어 밖에 있어 border-* 유틸리티를 이긴다. 그래서 sonner 가 읽는 --normal-border 를 토스트마다 바꾼다.
 */
const typeBorderClassNames = {
  success: "[--normal-border:var(--color-brand-500)]",
  error: "[--normal-border:var(--color-expense)]",
  warning: "[--normal-border:var(--color-warning)]",
  info: "[--normal-border:var(--color-brand-400)]",
}

const Toaster = ({ style, toastOptions, ...props }: ToasterProps) => {
  const { resolvedTheme = "system" } = useTheme()

  return (
    <Sonner
      theme={resolvedTheme as ToasterProps["theme"]}
      className="toaster group"
      // 받은 style 로 통째로 바꾸면 토큰이 사라지고 sonner 의 테마 기본 색이 나온다.
      style={
        {
          "--normal-bg": "var(--color-bg-elev)",
          "--normal-text": "var(--color-fg)",
          "--normal-border": "var(--color-border)",
          ...style,
        } as React.CSSProperties
      }
      toastOptions={{
        ...toastOptions,
        classNames: { ...typeBorderClassNames, ...toastOptions?.classNames },
      }}
      {...props}
    />
  )
}

export { Toaster }
