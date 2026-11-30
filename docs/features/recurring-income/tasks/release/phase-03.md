# Phase 03. 웹의 반복 수입 데이터 계층과 새 알림 표시

**Execution profile**: standard

## 목표

웹 서버가 반복 수입 설정 API를 부르고 응답을 검증하는 Service·Server Action을 만들고, 새 알림 종류를 알림 목록에 보여 준다.

**범위 외**: 거래 추가와 거래내역 화면(phase 04~05).

## 컨텍스트

- 호출 순서는 페이지 → Server Action(인증·Zod 입력 검증) → Service(API 호출·응답 스키마 검증)이다(`frontend/docs/adr/ADR-F25-server-action-authorization.md`, `frontend/docs/adr/ADR-F42-service-response-validation.md`).
- 따를 기존 구현: `frontend/src/actions/recurring-expense/index.ts`, `frontend/src/services/recurring-expense/recurring-expense-service.ts`, `frontend/src/lib/schemas/recurring-expense.ts`, `frontend/src/lib/schemas/responses/recurring-expense.ts`.
- 백엔드 계약(phase 01): 요청 `{ name, amount, categoryUuid, schedule: { kind: "DAY_OF_MONTH" | "LAST_DAY", dayOfMonth? } }`, 목록 `GET ...?month=YYYY-MM` → `{ items }`, 항목 `{ uuid, name, amount, categoryUuid, category, schedule: { kind, dayOfMonth }, processedForMonth }`.
- 알림 응답 스키마는 항목 단위로 검증해 모르는 종류를 건너뛴다(`frontend/src/lib/schemas/responses/notification.ts`).

**요구사항**: REQ1, REQ9

**근거 문서**: `docs/features/recurring-income/spec.md`, `docs/features/recurring-income/design.md`

## 의도 메모

- 입력 스키마는 일정 종류별로 나눈 discriminated union이다. `DAY_OF_MONTH`는 1일부터 31일까지의 정수, `LAST_DAY`는 일자 없음. 반복 지출의 1일부터 28일까지 받는 스키마는 건드리지 않는다.
- 수입·지출 설정의 Server Action은 각각 `/transactions`와 `/analytics`를 revalidate한다.

## 작업 항목

### 1. 타입과 스키마

`frontend/src/types/recurring-income.ts`(신규), 입력 스키마 `frontend/src/lib/schemas/recurring-income.ts`(신규, 등록과 부분 수정), 응답 스키마 `frontend/src/lib/schemas/responses/recurring-income.ts`(신규)를 만든다.

### 2. Service와 Server Action

`frontend/src/services/recurring-income/recurring-income-service.ts`(신규: 목록·등록·수정·종료), `frontend/src/actions/recurring-income/index.ts`(신규: `getRecurringIncomesAction(month?)`, `createRecurringIncomeAction`, `updateRecurringIncomeAction`, `endRecurringIncomeAction`)를 만든다. 실패 메시지는 「정기 수입 등록에 실패했습니다」 처럼 쓴다.

### 3. 새 알림 종류

`frontend/src/types/actions/notification.ts`와 `frontend/src/lib/schemas/responses/notification.ts`에 `RECURRING_INCOME_CREATED`를 더하고, `frontend/src/components/notifications/NotificationItem.tsx`에서 수입 아이콘(`TrendingUp`)과 brand 톤으로 보인다. 누르면 예산 알림처럼 이동하지 않고 읽음만 처리한다.

### 4. 테스트

- `frontend/src/__tests__/lib/schemas/recurring-income.test.ts`(신규): 31일·말일 통과, 0·32·소수·말일에 일자 동반 거절, 응답 스키마가 `LAST_DAY`의 `dayOfMonth: null`을 받음.
- `frontend/src/__tests__/actions/recurring-income/recurringIncomeActions.test.ts`(신규): 인증·가족 미선택 실패, 잘못된 입력은 API를 부르지 않음, 성공 시 revalidate, 목록에 `month` 전달.
- `frontend/src/__tests__/components/notifications/NotificationItem.test.tsx`: 새 종류가 표시되고 누르면 읽음 처리만 함. `frontend/src/__tests__/lib/schemas/responses/domain-schemas.test.ts`: 알림 목록이 새 종류를 버리지 않음.
- `frontend/docs/data-schema.md`의 API 목록과 타입 절에 반복 수입 설정을 더한다.
- `frontend/src/__tests__/lib/schemas/responses/service-coverage.test.ts`가 Service 파일마다 스키마 사용을 확인하면 새 Service가 통과하는지 본다.

## 검증

```bash
# cwd: <repo root>
cd frontend && pnpm test src/__tests__/lib/schemas/recurring-income.test.ts src/__tests__/actions/recurring-income src/__tests__/components/notifications src/__tests__/lib/schemas/responses
cd frontend && pnpm tsc --noEmit && pnpm lint && pnpm lint:md && pnpm test
```

## 변경 파일

| 파일 | 변경 |
| --- | --- |
| `frontend/src/types/recurring-income.ts` | 신규 |
| `frontend/src/lib/schemas/recurring-income.ts` | 신규 |
| `frontend/src/lib/schemas/responses/recurring-income.ts` | 신규 |
| `frontend/src/services/recurring-income/recurring-income-service.ts` | 신규 |
| `frontend/src/actions/recurring-income/index.ts` | 신규 |
| `frontend/src/types/actions/notification.ts` | 수정 |
| `frontend/src/lib/schemas/responses/notification.ts` | 수정 |
| `frontend/src/components/notifications/NotificationItem.tsx` | 수정 |
| `frontend/src/__tests__/lib/schemas/recurring-income.test.ts` | 신규 |
| `frontend/src/__tests__/actions/recurring-income/recurringIncomeActions.test.ts` | 신규 |
| `frontend/src/__tests__/components/notifications/NotificationItem.test.tsx` | 수정 |
| `frontend/src/__tests__/lib/schemas/responses/domain-schemas.test.ts` | 수정 |
| `frontend/docs/data-schema.md` | 수정 |
