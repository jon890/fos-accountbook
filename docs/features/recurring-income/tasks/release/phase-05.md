# Phase 05. 거래내역의 정기 등록 탭과 수입 설정 관리

**Execution profile**: standard

## 목표

거래내역의 「반복지출」 탭을 「정기 등록」 으로 바꾸고, 그 안에서 지출과 수입 설정을 나눠 보며 수입 설정의 이번 달 처리 여부 확인, 수정, 종료를 제공한다.

**범위 외**: MCP(후속 PR). 분석 화면의 고정지출 합계 계산은 바꾸지 않는다.

## 컨텍스트

- 페이지: `frontend/src/app/(authenticated)/transactions/page.tsx`. `tab=recurring`이면 `RecurringExpenseListWrapper`가 `getRecurringExpensesAction(currentMonth)`를 부른다. `currentMonth`는 `startDate.slice(0, 7)`이다.
- 탭: `frontend/src/app/(authenticated)/transactions/_components/TransactionsTabs.tsx`의 `TABS`.
- 지출 목록: `frontend/src/components/recurring-expense/RecurringExpenseList.tsx`, `RecurringExpenseItem.tsx`(수정은 `EditTransactionDialog` `type="recurring"`).
- 메뉴: `frontend/src/app/(authenticated)/menu/_components/MenuPageClient.tsx`의 「고정지출」 항목. 분석의 `/transactions?tab=recurring` 링크는 그대로 지출 쪽을 연다.
- 브라우저 테스트는 모의 백엔드 `frontend/browser/fake-backend.mjs`를 쓴다. phase 04가 거래 추가 라디오 이름을 바꿨으므로 `frontend/browser/add-transaction.spec.ts`도 고친다.

**요구사항**: REQ3, REQ7, REQ11

**근거 문서**: `docs/features/recurring-income/spec.md`, `docs/features/recurring-income/design.md`, `frontend/docs/flow.md`

## 의도 메모

- URL은 기존 `tab=recurring`을 쓰고 `kind=income`이면 수입, 그 밖에는 지출을 연다(설계 DECISION3). 탭 전환 때 `kind`는 지운다.
- 조회 월은 `startDate` 파라미터가 있으면 그 연월, 없으면 한국 시간 이번 달(`getMonthRange("Asia/Seoul")`)이다. 백엔드의 이번 달이 한국 시간 기준이기 때문이다(ADR-B21).
- 수입 수정 창은 545줄인 `EditTransactionDialog`에 넣지 않고 `EditRecurringIncomeDialog`로 나눈다. 입력 칸은 phase 04의 `TransactionFormFields`(`recurringKind="income"`)를 재사용한다.
- 종료 확인 문구: 「이 정기 수입을 종료할까요? 이미 기록된 수입은 그대로 남아요.」

## 작업 항목

### 1. 탭과 종류 전환

`TransactionsTabs.tsx`의 라벨을 「정기 등록」 으로 바꾸고 탭 전환 시 `kind`를 지운다. `transactions/_components/RecurringKindTabs.tsx`(신규)는 「지출」·「수입」 링크 탭을 보이고 `kind`만 바꾼다. `page.tsx`는 `kind`를 읽어 `RecurringIncomeListWrapper(month)` 또는 기존 지출 목록을 그린다. 수입 불러오기 실패 문구는 「정기 수입을 불러올 수 없습니다」 다.

### 2. 수입 목록과 수정·종료

`frontend/src/components/recurring-income/RecurringIncomeList.tsx`, `RecurringIncomeItem.tsx`, `EditRecurringIncomeDialog.tsx`(모두 신규). 항목은 「매월 N일」 또는 「매월 말일」 과 조회한 달 기준 「N월 기록됨」 또는 「N월 기록 전」 배지를 보인다(REQ3의 조회한 달). 수정 창은 이름·금액·수입 카테고리·일정을 바꾸고 「일정을 바꾸면 내일부터 새 날짜가 적용돼요」 안내를 보이며, 종료 버튼은 확인 창 뒤 `endRecurringIncomeAction`을 부른다. 빈 목록은 「등록된 정기 수입이 없습니다」 다.

### 3. 메뉴 진입

`MenuPageClient.tsx`의 「고정지출」 항목 이름을 「정기 등록」 으로 바꾸고 주소는 `/transactions?tab=recurring`으로 유지한다.

### 4. 단위 테스트

- `frontend/src/__tests__/app/transactions/page.test.tsx`: `tab=recurring&kind=income`이면 수입 목록에 조회 월을 넘기고 구성원을 조회하지 않음, `kind`가 없거나 다르면 지출 목록, `startDate` 없으면 서울 기준 이번 달.
- `frontend/src/__tests__/app/menu/page.test.tsx`: 「정기 등록」 이 `/transactions?tab=recurring`을 가리킴.
- `frontend/src/__tests__/components/recurring-income/RecurringIncomeList.test.tsx`(신규): 말일·31일 표시, 처리 배지, 빈 목록. `frontend/src/__tests__/components/recurring-income/EditRecurringIncomeDialog.test.tsx`(신규): 금액만 바꾸면 금액만 보냄, 말일로 바꾸면 `LAST_DAY`, 종료 확인 뒤 action 호출.
- `frontend/src/__tests__/components/transactions/TransactionsPageClient.test.tsx`, `frontend/src/__tests__/components/transactions/TransactionsTabs.test.tsx`: 탭 라벨 「정기 등록」 과 탭 전환 때 `kind` 삭제를 확인한다.

### 5. 브라우저 테스트와 문서

- `fake-backend.mjs`에 `/recurring-incomes` 목록·등록·수정·종료와 `RECURRING_INCOME_CREATED` 알림 한 건을 더한다.
- `frontend/browser/recurring-income.spec.ts`(신규): 거래 추가 → 정기 등록 → 수입 → 월급 25일 등록, 정기 등록 탭의 수입 쪽에 「N월 기록 전」 이 보임, 금액 수정과 종료, 메뉴와 분석의 고정지출 링크가 지출 쪽을 엶, 알림 목록에 새 알림이 보임.
- `add-transaction.spec.ts`의 「고정지출」 라디오를 「정기 등록」, 「고정지출 추가」 버튼을 「정기 지출 추가」 로 고친다. `transactions.spec.ts`의 「고정지출 추가」 부재 확인도 「정기 지출 추가」 로 바꿔 빈 확인이 되지 않게 한다. `frontend/docs/flow.md`의 거래내역 탭과 메뉴 진입을 갱신한다.

## 검증

```bash
# cwd: <repo root>
cd frontend && pnpm test src/__tests__/app/transactions src/__tests__/app/menu src/__tests__/components/recurring-income src/__tests__/components/transactions
cd frontend && pnpm tsc --noEmit && pnpm lint && pnpm lint:md && pnpm test
cd frontend && pnpm test:browser browser/recurring-income.spec.ts browser/add-transaction.spec.ts browser/transactions.spec.ts
cd frontend && pnpm test:browser
```

## 변경 파일

| 파일 | 변경 |
| --- | --- |
| `frontend/src/app/(authenticated)/transactions/_components/TransactionsTabs.tsx` | 수정 |
| `frontend/src/app/(authenticated)/transactions/_components/RecurringKindTabs.tsx` | 신규 |
| `frontend/src/app/(authenticated)/transactions/page.tsx` | 수정 |
| `frontend/src/components/recurring-income/RecurringIncomeList.tsx` | 신규 |
| `frontend/src/components/recurring-income/RecurringIncomeItem.tsx` | 신규 |
| `frontend/src/components/recurring-income/EditRecurringIncomeDialog.tsx` | 신규 |
| `frontend/src/app/(authenticated)/menu/_components/MenuPageClient.tsx` | 수정 |
| `frontend/src/__tests__/app/transactions/page.test.tsx` | 수정 |
| `frontend/src/__tests__/app/menu/page.test.tsx` | 수정 |
| `frontend/src/__tests__/components/recurring-income/RecurringIncomeList.test.tsx` | 신규 |
| `frontend/src/__tests__/components/recurring-income/EditRecurringIncomeDialog.test.tsx` | 신규 |
| `frontend/src/__tests__/components/transactions/TransactionsPageClient.test.tsx` | 수정 |
| `frontend/src/__tests__/components/transactions/TransactionsTabs.test.tsx` | 수정 |
| `frontend/browser/fake-backend.mjs` | 수정 |
| `frontend/browser/recurring-income.spec.ts` | 신규 |
| `frontend/browser/add-transaction.spec.ts` | 수정 |
| `frontend/browser/transactions.spec.ts` | 수정 |
| `frontend/docs/flow.md` | 수정 |
