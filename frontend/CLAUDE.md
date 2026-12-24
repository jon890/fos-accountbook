# CLAUDE.md — fos-accountbook

프론트엔드에서 Claude Code가 항상 따라야 할 규칙과 참조 문서 포인터.
저장소 공통 규칙(워크플로우 스킬, Task, 문서 작성, Git & PR)은 루트 `CLAUDE.md` 가 소유한다.

## 컨텍스트 문서

| 문서                                         | 내용                                 | 언제 읽을까                    |
| -------------------------------------------- | ------------------------------------ | ------------------------------ |
| [`docs/prd.md`](docs/prd.md)                 | 제품 목적, 주요 시나리오, 범위와 성공 기준 | 새 기능 추가 전                |
| [`docs/adr/INDEX.md`](docs/adr/INDEX.md)                 | 프론트엔드 기술 결정 기록 (ADR-F)    | 기술 결정 시, 아키텍처 질문 시 |
| [`docs/data-schema.md`](docs/data-schema.md) | 타입과 검증 스키마를 정의한 코드로 가는 목차, 형식을 바꿀 때의 규칙 | API 연동, 타입 정의 시         |
| [`docs/flow.md`](docs/flow.md)               | 여러 기능이 함께 지나는 흐름, 기능별 문서 링크 | 기능 사이의 흐름 변경 시       |
| [`docs/features/`](docs/flow.md#상세-설계)  | 화면과 기능 하나의 동작과 규칙(`<기능>/design.md`) | UI/UX 수정, 그 기능의 동작 변경 시 |
| [`docs/glossary.md`](docs/glossary.md)       | 이 저장소에서 뜻을 따로 정한 말      | 예산, 생활비, 고정지출 같은 말을 쓸 때 |
| [`docs/code-architecture.md`](docs/code-architecture.md) | 폴더마다 넣는 것, 의존 방향, 이름 규칙 | 새 파일을 둘 때, 레이어 경계 검토 |
| [`docs/testing-strategy.md`](docs/testing-strategy.md) | 테스트 범위·전략·우선순위 | 테스트 추가/삭제 시 |

### 상황별 ADR 필수 참조

아래 작업을 할 때는 해당 ADR을 반드시 먼저 읽는다 — 라이브러리 고유 함정·실험 결과·정책 근거가 담겨 있어 모르고 진행하면 버그 재발 위험.

| 상황 | 필수 확인 ADR |
|---|---|
| Server Action 작성 / Actions-Services 경계 | [ADR-F04](docs/adr/ADR-F04-actions-services-separation.md) — `actions/`와 `services/` 엄격 분리 |
| Page에서 데이터 조회 | [ADR-F12](docs/adr/ADR-F12-page-action-data-access.md) — Page에서 `serverApiGet` 직접 호출 금지, Action 경유 |
| HTTP 클라이언트 / 재시도 설정 | [ADR-F05](docs/adr/ADR-F05-ky-http-client.md) — ky 사용. [ADR-F31](docs/adr/ADR-F31-get-retry-timeout.md) — 재시도는 GET 만, 타임아웃 5초 |
| NextAuth 세션/토큰 수정 | [ADR-F03](docs/adr/ADR-F03-nextauth-jwt-strategy.md) — JWT 전략, profile 캐싱, 만료 5분 전 갱신 |
| 401 응답 / 토큰 만료 처리 | [ADR-F26](docs/adr/ADR-F26-unauthorized-session-redirect.md) — 401 을 `A002`(세션 만료) 로 변환, 인증 에러는 기본값으로 숨기지 않고 로그인 리다이렉트 |
| DropdownMenu 안 Server Action 호출 | [ADR-F27](docs/adr/ADR-F27-dropdown-direct-action.md) — `form` submit 금지, `onSelect` 에서 preventDefault 후 직접 호출 |
| Server Action 입력 검증 | [ADR-F06](docs/adr/ADR-F06-zod-runtime-validation.md) — Zod 런타임 검증 필수 |
| Shadcn / Tailwind v4 스타일 | [ADR-F07](docs/adr/ADR-F07-shadcn-tailwind-css.md) — 시맨틱 그라디언트 클래스, 하드코딩 금지 |
| 색 토큰 작성 (brand/semantic/surface) | [ADR-F13](docs/adr/ADR-F13-oklch-color-system.md) — OKLCH 평면 값. hex/rgb/hsl 금지 |
| 강조 배경 위 텍스트 색 (Badge / 강조 라벨) | [ADR-F23](docs/adr/ADR-F23-semantic-foreground-tokens.md) — `text-expense-fg` 같은 시맨틱 foreground 토큰 사용. `text-white` / `text-black` 금지 |
| 폰트 추가 / 수치 표기 | [ADR-F14](docs/adr/ADR-F14-pretendard-variable-font.md) — Pretendard Variable + Inter (`.num` / tabular-nums) |
| dark mode 셀렉터 | [ADR-F15](docs/adr/ADR-F15-data-theme-attribute.md) — `[data-theme="dark"]` 만. `.dark` 신규 사용 금지 |
| 카테고리 분포·월 집계 stat 추가 | [ADR-F30](docs/adr/ADR-F30-backend-monthly-aggregation.md) — 백엔드 집계 API 를 부른다. 목록을 받아 프론트에서 더하지 않는다 |
| URL searchParams 기반 input/필터 | [ADR-F17](docs/adr/ADR-F17-search-params-draft.md) — useEffect 안 setState 금지, `draft ?? current` derived value 패턴 |
| Jest 테스트 추가 | [ADR-F09](docs/adr/ADR-F09-jest-mock-testing.md) — MSW 아닌 jest.mock 방식 |
| 실시간 업데이트 vs revalidate | [ADR-F10](docs/adr/ADR-F10-recurring-server-actions.md) — Server Action + `revalidatePath` 유지 |
| PR 코드 리뷰 방식 수정 | [ADR-M05](../docs/adr/ADR-M05-claude-pr-review.md) — Claude 리뷰와 머지 관문 |
| 디자인 lint 규칙 켜기 / 예외 추가 | [ADR-F43](docs/adr/ADR-F43-design-lint-ratchet.md) — 0건이 된 규칙만 켜고, 예외는 설정 파일에 이유와 함께 둔다 |

---

## 아키텍처 레이어 규칙

`Page (app/) → Action (actions/) → Service (services/) → lib/server/api`.
폴더마다 넣는 것과 의존 방향은 [`docs/code-architecture.md`](docs/code-architecture.md) 를 따른다.

---

## 코딩 규칙

### 스타일링

상황별 ADR 필수 참조 표의 [ADR-F07](docs/adr/ADR-F07-shadcn-tailwind-css.md), F13, F14, F15, F23 을 따른다.
하드코딩 색상은 쓰지 않는다.
`pnpm lint` 의 `shadcn/*` 규칙을 끄거나 낮추지 않는다. 오류 문구가 알려 주는 토큰이나 컴포넌트 변형으로 고친다([ADR-F43](docs/adr/ADR-F43-design-lint-ratchet.md)).
화면 바깥 여백과 카드 여백은 [ADR-F35](docs/adr/ADR-F35-mobile-spacing.md) 를 따른다.

---

## 금지사항

- `alert()`, `confirm()`, `prompt()` 는 쓰지 않는다. [ADR-F08](docs/adr/ADR-F08-sonner-toast-alerts.md) 의 sonner 토스트를 사용한다.
- 클라이언트 코드에 `console.log` 를 남기지 않는다. 서버 로그는 `lib/server/api/logging.ts` 를 거친다.
- 클라이언트 코드는 `@/lib/env/server.env` 의 `serverEnv` 를 import 하지 않고, `NEXT_PUBLIC_` 이 없는 `process.env` 값을 직접 읽지 않는다.
- Server Action 권한 검증은 [ADR-F25](docs/adr/ADR-F25-server-action-authorization.md) 의 3 패턴 중 하나로 명시한다.
  - `formData.get("familyUuid")` 단순 신뢰 금지 — 클라이언트 주입 시 권한 상승 위험
- **ActionError 코드 분리** — 권한·검증 실패 시 에러 코드를 정확히 구분한다. 클라이언트가 코드로 분기하므로 묶으면 핸들러 오동작 위험.
  - 가족 미선택 (`getSelectedFamilyUuid() === null`): `ActionError.familyNotSelected()` (F002). `ActionError.invalidInput("familyUuid", ...)` 는 쓰지 않는다.
  - 기준 패턴은 `actions/notification/mark-notification-read-action.ts` 이다.
  - 가족 불일치 (다른 familyUuid 접근): `new ActionError(ErrorCode.NOT_FAMILY_MEMBER, "...")` (F003)
  - 등록과 수정, 초대 링크의 생성과 목록 조회는 화면의 가족을 받아 `requireScreenFamily()` 로 대조한다. 창은 고치는 항목의 가족이나 `useFamilyAtOpen()` 을 보낸다. 액션마다 따로 비교하지 않는다 ([ADR-F44](docs/adr/ADR-F44-screen-family-check.md))
  - 인증 실패: `ActionError.unauthorized()`
- **외부 UUID 입력 형식 검증 필수** — Server Action 파라미터로 받은 UUID 가 API 경로에 직접 삽입될 때는 형식 검증 후 사용한다 (예: `notificationUuid`, `categoryUuid`).
  - 기준 패턴: `actions/invitation/_schemas.ts` 의 Zod `z.string().uuid()` 스키마
  - 세션의 `familyUuid` 는 사용자가 고칠 수 있는 쿠키에서 온다. 형식은 세션을 만들 때 확인하므로 액션에서 다시 확인하지 않는다. 구성원인지는 백엔드가 요청마다 확인한다 ([ADR-F03](docs/adr/ADR-F03-nextauth-jwt-strategy.md))

---

## 테스트

- 위치: `src/__tests__/`
- 실행: `pnpm test` / `pnpm test:ci`
- 해상도별 화면 검증: `browser/`의 Playwright 테스트, `pnpm test:browser` ([ADR-F34](docs/adr/ADR-F34-browser-tests-fake-backend.md)).
  화면이 새 백엔드 경로를 부르면 가짜 백엔드에 더한다.
- 느린 망과 여러 탭에서 가족을 바꾸는 검증: `e2e/`, `pnpm test:e2e`.
