# Common Pitfalls — fos-accountbook

## 이 문서 쓰는 법

함정은 두 가지로 나뉜다.

- **자동 검출형** — `auto-gate:` 값이 있는 항목. 빌드·lint·타입 게이트가 자동으로 막는다. 별도 self-check 불필요.
- **판단형** — `auto-gate: —` 인 항목. 설계·UX·권한 판단이 필요하다. **아래 인덱스 표에서 작업 종류에 해당하는 항목만 골라 읽는다.**

전체를 매번 통독하지 않는다. 인덱스로 필요한 항목만 참조한다.

## 작업종류→함정 인덱스

| 작업 종류 | 봐야 할 함정 | 자동 점검 |
|---|---|---|
| markdown/task 문서 작성 | CODE-3 | `pnpm lint:md` |
| 색 토큰 / Tailwind 스타일 | CODE-1, CODE-2 | — |
| Server Action 작성 | CLAUDE.md, [가족 권한 확인](../../../docs/code-architecture.md#가족-권한-확인), [ADR-F06](../../../docs/adr/ADR-F06-zod-runtime-validation.md) 참조 | — |
| App Router 경계 / 컴포넌트 | CODE-4, CODE-5, CODE-6 | — |
| 드롭다운 메뉴에서 Server Action 호출 | CODE-7 | — |
| 주소 값으로 시작하는 입력과 필터 | CODE-8 | `pnpm lint` |

---

## 코드 패턴 함정

PR 리뷰에서 반복된 코드 패턴이다. 도메인 코드를 작성할 때도 참조한다.

### CODE-1 · trigger: color-token · auto-gate: —

CSS custom property 키는 as CSSProperties 단언 필요

- **증상**: `style={{ "--my-var": value }}` 가 `Properties<>` 인덱스에 없는 키라 type-check 실패 (TS2353).
- **Good**: `as CSSProperties` 단언은 그대로 유지. 단 값 부분에 number 직접 넣지 말고 `String(num)` 명시 변환으로 의도 명확화.
- **Why**: custom property 키 자체가 단언 원인이라 단언을 제거할 수 없다. 값 변환만이 의미 있다.

### CODE-2 · trigger: color-token · auto-gate: —

inline style vs Tailwind arbitrary class (PR #81)

- **증상**: 토큰 var() 적용에 `style={{ color: "var(--token)" }}` 사용.
- **Good**: 단일 색상 / 크기 / 길이 토큰은 `className="text-[var(--token)]"` arbitrary class (프로젝트 관례). 다중 CSS property 또는 동적 계산 필요할 때만 inline style.
- **예외**: SVG presentation attribute var() 미해결 우회 같은 경우 inline style 정당.

### CODE-3 · trigger: markdown-write · auto-gate: md-lint

JSDoc/TSDoc 코멘트에 Tailwind 클래스 패턴 금지

- **증상**: Tailwind v4 의 content scanner 가 `.ts`/`.tsx` 코멘트뿐 아니라 `frontend/` 아래 `docs/`·`.claude/skills/` 의 `.md` 파일까지 클래스 후보로 추출. arbitrary value 안에 와일드카드나 중괄호가 포함된 패턴이 layer utilities 에 invalid CSS 를 생성 → `Unexpected token` parse error → 모든 페이지 500.
- **Good**: 클래스 패턴을 prose 로 표현 (예: "color-cat 토큰 (canonical key 별)"). 코드 예시가 필요하면 `text-[var(--color-cat-KEY)] 형태` 처럼 placeholder(KEY) 로 쓴다.
- **검출**: 닫힌 `[...]` arbitrary 값 안에 와일드카드나 중괄호가 든 경우 위험 — `pnpm lint:md`(`scripts/check-tailwind-md.mjs`)가 CI 에서 자동 차단 ([ADR-F29](../../../docs/adr/ADR-F29-tailwind-markdown-scan.md)).
- **Why**: 한 번 발생하면 dev 서버가 통째로 다운된다. `@source not` 안전망은 Turbopack(Next 16 dev)에서 미작동이라(2026-06 실측) 쓰지 않고, 패턴을 안전 표기로 바꾸는 lint 게이트가 유일한 확실한 차단이다.

### CODE-4 · trigger: app-router · auto-gate: —

App Router 경계 위반

- **증상**: `actions/` 가 `lib/server/api` 거치지 않고 `fetch` 직접 호출. `services/` 가 `revalidatePath` / `requireAuth` 호출.
- **Good**: 레이어 규칙 준수 — `actions/` → `services/` → `lib/server/api`.
- **검출**: `grep -nE 'fetch\(' src/actions/` — lib/server/api 경유 없이 직접 fetch 있으면 의심.
- **Why**: 레이어 경계 위반이 누적되면 인증 / 검증 우회 가능성이 생긴다.

### CODE-5 · trigger: app-router · auto-gate: —

Shadcn 우회

- **증상**: native `<button>` / `<select>` / `<dialog>` 직접 사용. 인라인 overlay 모달이 `Dialog` / `AlertDialog` 대신 `<div>`.
- **Good**: `src/components/ui/` 의 Shadcn 컴포넌트 우선 사용.
- **Why**: Shadcn 접근성 / 키보드 내비게이션 / 테마 통합이 native 직접 사용 시 무력화된다.

### CODE-6 · trigger: app-router · auto-gate: —

revalidatePath 누락

- **증상**: write Server Action 데이터 변경 후 `revalidatePath` 누락 → stale UI.
- **Good**: 데이터를 변경하는 모든 Server Action 끝에 `revalidatePath` 호출.
- **검출**: `grep -rn 'revalidatePath' src/actions/` — write action 수 대비 revalidatePath 호출 수 점검.
- **Why**: Next.js App Router 캐시가 갱신되지 않아 사용자에게 이전 데이터가 노출된다.

### CODE-7 · trigger: dropdown-action · auto-gate: —

`DropdownMenuItem` 안에서 form submit 금지

- **증상**: `DropdownMenuItem` 안의 `<form action>` 이 제출되지 않는다. 로그아웃 버튼이 이 구조라 늘 동작하지 않았다.
- **Good**: `onSelect` 에서 `event.preventDefault()` 로 자동 닫힘을 막고 Server Action 을 직접 부른다. 예시는 `src/components/layout/Header.tsx` 의 로그아웃이다.
- **Why**: 항목을 누르면 Radix 가 메뉴를 닫으며 Portal 을 없앤다. form 이 제출되기 전에 DOM 에서 사라진다.
- **쓰지 않는 방법**: form 을 메뉴 밖으로 빼면 항목 배치가 깨지고 닫힘과 제출의 순서를 다시 맞춰야 한다. `setTimeout` 으로 닫힘을 늦추면 타이밍에 기대게 된다.

### CODE-8 · trigger: search-params-input · auto-gate: eslint

주소 값을 따라가는 입력은 effect 가 아니라 draft 로 만든다

- **증상**: 주소가 바뀔 때 입력을 맞추려고 `useEffect` 안에서 `setState` 를 부른다. `react-hooks/set-state-in-effect` 오류가 나고 렌더가 연달아 일어난다.
- **Good**: 사용자가 고친 값만 draft 상태에 두고 `draft ?? 주소 값` 을 보인다. 주소에 반영한 뒤 draft 를 `null` 로 되돌린다. 예시는 `transactions/_components/AmountRangeFilter.tsx` 다. props 를 따라갈 때도 같다.
- **예외**: 창이 열릴 때 조회를 시작하는 로딩 표시처럼 파생 값으로 바꿀 수 없으면 그 줄만 `eslint-disable-next-line` 으로 허용한다. 예시는 `AddTransactionDialog.tsx` 의 카테고리 조회다.
- **쓰지 않는 방법**: 입력마다 `router.replace` 를 부르면 글자마다 화면 이동이 일어난다. 주소를 `key` 로 주어 다시 마운트하면 팝오버의 열림 같은 다른 상태까지 사라진다.

---

fos-accountbook 전용. 다른 레포는 각자 common-pitfalls 유지.
