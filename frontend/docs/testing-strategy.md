# fos-accountbook 프론트엔드 테스트 전략

> 최종 업데이트: 2026-12-24

## 1. 테스트 피라미드

```
┌─────────────────────────────────────┐
│   Browser (Playwright, 가짜 백엔드)  │  ← 해상도별 화면 검증
├─────────────────────────────────────┤
│   Contract (OpenAPI snapshot diff)  │  ← 백엔드 스냅샷 기반 타입 drift 감지
├─────────────────────────────────────┤
│   Component (Testing Library)       │  ← 행, 날짜 머리와 수정 시트의 사용자 동작
├─────────────────────────────────────┤
│   Unit (jest.mock Server Actions)   │  ← 핵심 계층. Action → Service mock
└─────────────────────────────────────┘
```

### 계층별 역할

| 계층      | 도구                               | 목적                                            | 실행 시점   |
| --------- | ---------------------------------- | ----------------------------------------------- | ----------- |
| Unit      | Jest + jest.mock                   | Server Action의 Zod 검증, 인증, revalidate 동작 | `pnpm test` |
| Component | Testing Library                   | UI 컴포넌트 렌더링과 사용자 동작               | `pnpm test` |
| Contract  | openapi-typescript + tsc           | 백엔드 API 스키마와 프론트 타입 동기화 검증     | CI pipeline |
| Browser   | Playwright + 가짜 백엔드           | 모바일과 데스크톱 폭에서 화면 배치와 여백 검증  | `pnpm test:browser`, CI browser job |
| E2E       | Playwright + 가짜 백엔드 + 느린 프록시 | 느린 망과 여러 탭에서 가족을 바꾸는 중의 화면과 저장 검증 | `pnpm test:e2e`, CI e2e job |

---

## 2. Unit 테스트 규칙 (Server Actions)

### 2.1 기본 원칙

- **jest.mock 방식** (MSW 아님 — [ADR-F09](adr/ADR-F09-jest-mock-testing.md))
- Service 함수를 mock하고 Action의 **Zod 검증, 인증, revalidate** 동작을 테스트한다.
- 테스트 위치: `src/__tests__/actions/`

### 2.2 필수 테스트 시나리오 (모든 Server Action)

| 시나리오          | 검증 내용                                               |
| ----------------- | ------------------------------------------------------- |
| 정상 동작         | Zod 통과 → Service 호출 → revalidatePath 호출           |
| Zod 검증 실패     | 잘못된 입력 → `{ success: false }` + Service 미호출     |
| 미인증            | `requireAuth` → 에러 반환, Service 미호출               |
| familyUuid 미선택 | `getSelectedFamilyUuid` → null → familyNotSelected 에러 |
| Service 에러      | API 호출 실패 → `handleActionError`로 안전하게 처리     |

### 2.3 mock 패턴

```typescript
// 표준 mock 셋업
jest.mock("@/lib/env/server.env", () => ({
  serverEnv: { BACKEND_API_URL: "http://localhost:8080" },
}));
jest.mock("@/lib/server/auth/auth", () => ({
  handlers: {},
  auth: jest.fn(),
  signIn: jest.fn(),
  signOut: jest.fn(),
}));
jest.mock("@/lib/server/auth/auth-helpers");
jest.mock("@/services/<domain>/<service-name>");
jest.mock("next/cache");
```

---

## 3. OpenAPI 계약 검증

### 3.1 목적

백엔드 API 응답 구조가 변경되었을 때 **프론트 빌드 시점에 감지**. 로컬 서버 실행 없이 검증.

### 3.2 흐름

```
Backend CI (artifact)
    │
    └── openapi-snapshot.json (GitHub Actions artifact)
            │
            ▼
Frontend CI
    │
    ├── artifact 다운로드
    ├── npx openapi-typescript openapi-snapshot.json \
    │       -o src/types/generated-api.d.ts
    ├── tsc --noEmit (수동 타입과 호환성 검사)
    └── drift 감지 → CI 실패
```

### 3.3 타입 생성 전략

- **생성된 타입은 검증 전용** (코드에서 직접 import하지 않음)
- 수동 타입(`src/types/`)이 원본, 생성 타입과 호환성만 검사
- 이유: 프론트 타입에 UI 전용 필드, 변환 로직이 포함될 수 있으므로

### 3.4 향후 자동화 (CI 워크플로)

```yaml
# .github/workflows/contract-check.yml (예시)
name: API Contract Check
on:
  workflow_run:
    workflows: ["Backend CI"]
    types: [completed]

jobs:
  check:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/download-artifact@v4
        with:
          name: openapi-snapshot
          github-token: ${{ secrets.GITHUB_TOKEN }}
          run-id: ${{ github.event.workflow_run.id }}
      - run: npx openapi-typescript openapi-snapshot.json -o src/types/generated-api.d.ts
      - run: npx tsc --noEmit
```

---

## 4. 테스트 커버리지 현황

### 반복 지출 Server Actions (v2)

| Action                            | 테스트 상태     | 파일                                   |
| --------------------------------- | --------------- | -------------------------------------- |
| `createRecurringExpenseAction`    | ✅ 4개 시나리오 | `createRecurringExpenseAction.test.ts` |
| `updateRecurringExpenseAction`    | ❌ 추가 필요    | —                                      |
| `deleteRecurringExpenseAction`    | ❌ 추가 필요    | —                                      |
| `getRecurringExpensesAction`      | ❌ 추가 필요    | —                                      |
| `getRecurringExpensesTotalAction` | ❌ 추가 필요    | —                                      |

### 공통 누락 시나리오

| 시나리오                       | 해당 Action |
| ------------------------------ | ----------- |
| familyUuid 미선택 시 에러      | 모든 Action |
| Service 호출 실패 시 에러 처리 | 모든 Action |

---

## 5. 컴포넌트 테스트

### 대상

- `TransactionRow`: 설명 대체 제목, 작성자, 지출과 수입 금액, 키보드 수정 진입, 날짜 없는 반복 일정과 상태 배지.
- `DateGroupSection`과 `DayTransactionList`: 달력 날짜 링크, 지출과 수입 합계, 공용 행 표시.
- `AddTransactionDialog`와 `EditTransactionDialog`: 종류 선택, 입력과 저장, 삭제 확인, 반복 지출 종료 취소와 성공, 실패 후 재시도.

### 도구

- `@testing-library/react`와 `@testing-library/user-event`를 사용한다.
- Server Component의 데이터 전달은 기존 Jest mock으로 검증하고, 실제 Next 렌더링은 브라우저 테스트로 확인한다.

---

## 6. 브라우저 테스트

결정과 근거는 [ADR-F34](adr/ADR-F34-browser-tests-fake-backend.md) 가 소유한다.

### 구조

| 구성 | 하는 일 |
| --- | --- |
| 웹 서버 | 빌드한 Next 서버를 띄운다. `BROWSER_WEB_SERVER=dev` 면 개발 서버를 띄운다 |
| 가짜 백엔드 | `BACKEND_API_URL` 이 가리키는 HTTP 서버. 화면이 부르는 경로에 고정 응답을 준다. 모르는 경로를 받으면 기록하고 테스트를 실패시킨다 |
| 세션 fixture | `AUTH_SECRET` 으로 NextAuth 세션 쿠키를 만들고 `backend_access_token` 쿠키와 함께 넣는다 |
| project | `mobile`(390×844), `desktop`(1280×900). 같은 spec 을 두 폭으로 돌린다 |

### 단언 방식

- 여백과 위치는 `boundingBox()` 와 `getComputedStyle()` 로 숫자를 단언한다. 스크린샷 비교는 쓰지 않는다.
- 폭에 따라 기대값이 다르면 `testInfo.project.name` 으로 나눈다.
- 거래 목록은 작성자와 날짜 링크, 한 번 눌러 수정, 반복 일정과 반영 상태, 추가 진입 단일화를 두 폭에서 확인한다. 모바일 행의 최소 높이와 가로 넘침도 단언한다.

### 새 화면을 검사할 때

1. 그 화면이 부르는 백엔드 경로를 가짜 백엔드에 더한다.
2. `browser/{화면}.spec.ts` 를 만든다.

### 가족 전환 테스트 (`e2e/`)

- `family-switch-race.e2e.ts`: 전환 전에 떠난 화면 요청의 응답이 늦게 와도 새 가족의 화면과 저장이 유지되는지 확인한다.
- `family-mismatch.e2e.ts`: 다른 탭이 가족을 바꿨는데 이 탭은 이전 가족을 보일 때, 저장하지 않고 알리는지 확인한다.
- 지연은 로컬에서 0.2초, 0.8초, 2초를 모두 돌리고 CI 에서는 0.8초만 돌린다. 세 값을 모두 돌리면 화면 테스트보다 오래 걸린다. 고치기 전 코드에서 0.8초와 2초는 30번 모두 실패하고 0.2초는 4번만 실패해, 0.8초 하나로도 결함을 잡는다.

---

## 7. 실행 방법

```bash
# 전체 테스트
pnpm test

# 특정 테스트
pnpm test -- --testPathPattern="recurring-expense"

# CI 모드
pnpm test:ci

# 타입 검사
pnpm exec tsc --noEmit

# 브라우저 테스트 (처음 한 번 pnpm exec playwright install chromium)
pnpm test:browser

# 느린 망과 여러 탭의 가족 전환 테스트
pnpm test:e2e
```
