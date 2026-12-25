# ADR 목록 (프론트엔드)

프론트엔드 결정은 여기, 백엔드는 `backend/docs/adr/INDEX.md`, 저장소 전체는 `docs/adr/INDEX.md` 가 소유한다.
새 결정은 파일 하나를 만들고 아래 표에 한 줄을 더한다([ADR-M02](../../../docs/adr/ADR-M02-individual-adr-files.md)).

| 번호 | 결정 | 상태 |
| --- | --- | --- |
| [ADR-F01](ADR-F01-app-router.md) | Next.js App Router 선택 | accepted |
| [ADR-F02](ADR-F02-server-components-first.md) | Server Components 우선 전략 | accepted |
| [ADR-F03](ADR-F03-nextauth-jwt-strategy.md) | NextAuth v5 JWT 전략 | accepted |
| [ADR-F04](ADR-F04-actions-services-separation.md) | Actions/Services 계층 분리 | accepted |
| [ADR-F05](ADR-F05-ky-http-client.md) | ky HTTP 클라이언트 | accepted |
| [ADR-F06](ADR-F06-zod-runtime-validation.md) | Zod 런타임 검증 | accepted |
| [ADR-F07](ADR-F07-shadcn-tailwind-css.md) | Shadcn + Tailwind CSS v4 | accepted |
| [ADR-F09](ADR-F09-jest-mock-testing.md) | MSW vs jest.mock — 테스트 방식 | accepted |
| [ADR-F10](ADR-F10-recurring-server-actions.md) | 반복 지출 상태 관리 — Server Action 방식 유지 | accepted |
| [ADR-F11](ADR-F11-ci-code-review.md) | CI 코드 리뷰 워크플로 설계 ([ADR-M05](../../../docs/adr/ADR-M05-claude-pr-review.md) 로 대체) | superseded |
| [ADR-F13](ADR-F13-oklch-color-system.md) | OKLCH 색 시스템 채택 | accepted |
| [ADR-F14](ADR-F14-pretendard-variable-font.md) | Pretendard Variable 폰트 도입 | accepted |
| [ADR-F15](ADR-F15-data-theme-attribute.md) | next-themes attribute='data-theme' | accepted |
| [ADR-F16](ADR-F16-category-breakdown-aggregation.md) | 카테고리 월 분포는 Server Action 측 집계 (superseded → [ADR-F30](ADR-F30-backend-monthly-aggregation.md)) | superseded |
| [ADR-F18](ADR-F18-react-daypicker-migration.md) | react-day-picker → @daypicker/react 패키지 이전 | accepted |
| [ADR-F19](ADR-F19-typescript-major-migration.md) | TypeScript 5.9 → 6.0 메이저 이전 + breaking 대응 패턴 | accepted |
| [ADR-F22](ADR-F22-sensitive-server-components.md) | 민감 정보를 다루는 컴포넌트는 Server Component 로 유지 + Client 핸들러는 children 슬롯 | accepted |
| [ADR-F29](ADR-F29-tailwind-markdown-scan.md) | Tailwind v4 markdown 스캔 위험 패턴 차단 — md-lint 게이트 + 안전 표기 | accepted |
| [ADR-F30](ADR-F30-backend-monthly-aggregation.md) | 월 합계와 추이는 백엔드 집계 API 를 부른다 | accepted |
| [ADR-F31](ADR-F31-get-retry-timeout.md) | 백엔드 호출 재시도는 GET 만 하고 타임아웃을 명시한다 | accepted |
| [ADR-F34](ADR-F34-browser-tests-fake-backend.md) | 브라우저 테스트는 가짜 백엔드와 직접 만든 세션으로 돌린다 | accepted |
| [ADR-F38](ADR-F38-dark-mode-tokens-and-theme-choice.md) | 다크 모드 색은 토큰이 맡는다 | accepted |
| [ADR-F39](ADR-F39-navigation-pending-feedback.md) | 화면 전환 대기 표시는 공용 라우터 훅과 상단 진행 막대가 맡는다 | accepted |
| [ADR-F42](ADR-F42-service-response-validation.md) | services 가 받는 백엔드 응답도 Zod 로 검증한다 | accepted |
| [ADR-F43](ADR-F43-design-lint-ratchet.md) | 디자인 lint 는 `@shadcn/lint` 로 하고, 위반이 0건이 된 규칙부터 켠다 | accepted |

## 지운 기록

여기에는 기술이나 구조를 고른 기록만 둔다. 화면, 동작, 권한, 코드 작성 규칙만 적은 기록은 2026-12-25 에 지우고, 지금도 필요한 규칙과 이유를 아래 자리로 옮겼다.

지운 본문은 [커밋 2a55a437](https://github.com/jon890/fos-accountbook/tree/2a55a4372715c5baa4ce4e3c5c203bdfc437abc7/frontend/docs/adr) 에서 볼 수 있다. F04 와 F38 에서 덜어 낸 규칙도 같은 커밋에 있다. F44 는 그 뒤에 알림 규칙이 더해져 마지막 본문이 [커밋 7a9b058](https://github.com/jon890/fos-accountbook/blob/7a9b058/frontend/docs/adr/ADR-F44-screen-family-check.md) 에 있다. 지운 번호는 다시 쓰지 않는다.

| 지운 번호 | 결정 | 옮긴 자리 |
| --- | --- | --- |
| F08 | alert() 대신 sonner 토스트 | [토스트와 확인창](../features/app-shell/design.md#토스트와-확인창) |
| F12 | Page에서 serverApiGet 직접 호출 금지 | [화면이 액션을 거치는 이유](../code-architecture.md#화면이-액션을-거치는-이유) |
| F17 | URL searchParams 와 입력은 draft 패턴 | [common-pitfalls CODE-8](../../.claude/skills/_shared/common-pitfalls.md) |
| F20 | 인증 안 한 사용자의 `/` 는 Landing | [소개 화면](../features/landing/design.md#소개-화면) |
| F21 | Add/Edit Transaction 다이얼로그 단일화 | [거래 등록과 수정](../features/transaction-entry/design.md) |
| F23 | 강조 배경 위 글자 색 토큰 | [전역 스타일](../../src/app/globals.css) 의 `-fg` 토큰 주석 |
| F24 | sonner richColors OFF 와 토큰 직접 매핑 | [토스트 부품](../../src/components/ui/sonner.tsx) 주석 |
| F25 | Server Action 권한 검증 3-패턴 | [가족 권한 확인](../code-architecture.md#가족-권한-확인) |
| F26 | 백엔드 401 을 인증 만료로 처리 | [로그인 만료](../flow.md#로그인-만료) |
| F27 | `DropdownMenuItem` 안에서 form submit 금지 | [common-pitfalls CODE-7](../../.claude/skills/_shared/common-pitfalls.md) |
| F28 | brand 색 Teal 에서 Toss Blue 로 변경 | [전역 스타일](../../src/app/globals.css) 의 brand 토큰 주석 |
| F32 | 달력을 첫 화면으로, 한 달 목록을 한 번에 | [달력 홈](../features/calendar-home/design.md#이렇게-정한-이유), [이번 달을 정하는 기준](../features/analytics/design.md#이번-달을-정하는-기준) |
| F33 | 메뉴는 하단 탭의 「전체」 에 모은다 | [전체 메뉴](../features/app-shell/design.md#전체-메뉴) |
| F35 | 바깥 여백은 레이아웃, 카드 여백은 카드 부품 | [여백](../features/app-shell/design.md#여백) |
| F36 | 검색 노출, 링크 미리보기, 아이콘 | [소개 화면과 검색 노출](../features/landing/design.md) |
| F37 | 거래 목록은 공용 행 하나 | [거래 내역](../features/transaction-list/design.md), [수정과 삭제](../features/transaction-entry/design.md#수정과-삭제) |
| F40 | 시트 안 숫자패드와 저장할 수 없는 이유 | [숫자패드](../features/transaction-entry/design.md#숫자패드), [저장](../features/transaction-entry/design.md#저장) |
| F41 | 300건씩 받고 화면이 거른다 | [거래 내역](../features/transaction-list/design.md#검색과-필터) |
| F44 | 화면의 가족과 고른 가족이 다르면 저장하지 않는다 | [화면의 가족 대조](../../../docs/features/family-switch-race/design.md#저장할-때-화면의-가족을-대조한다) |
