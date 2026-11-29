# Phase 04. 거래 추가의 정기 등록

**Execution profile**: standard

## 목표

거래 추가 시트의 「고정지출」 을 「정기 등록」 으로 바꾸고, 그 안에서 수입과 지출을 골라 반복 설정을 등록한다.

**범위 외**: 거래내역 정기 등록 탭과 수정·종료(phase 05), 브라우저 테스트(phase 05). 라디오·버튼 이름 변경으로 깨지는 `frontend/browser/add-transaction.spec.ts`, `frontend/browser/transactions.spec.ts`는 phase 05가 고친다.

## 컨텍스트

- 시트: `frontend/src/components/transactions/dialogs/AddTransactionDialog.tsx`. 세 번째 라디오 `value="recurring"`과 `createRecurringWrapper`가 반복 지출을 등록한다.
- 입력 칸: `frontend/src/components/transactions/forms/TransactionFormFields.tsx`. `type === "recurring"`이면 이름·결제일(1일부터 28일)을 보이고 카테고리는 EXPENSE만 보인다.
- 저장 버튼 안내: `frontend/src/lib/client/transaction-form-readiness.ts`(`getMissingField`, ADR-F40).
- phase 03의 `createRecurringIncomeAction`과 `frontend/src/lib/schemas/recurring-income.ts`를 쓴다.

**요구사항**: REQ1, REQ3, REQ4

**근거 문서**: `docs/features/recurring-income/spec.md`, `docs/features/recurring-income/design.md`, `frontend/docs/flow.md`

## 의도 메모

- `TransactionType`의 `"recurring"` 값과 기존 지출 등록 경로는 유지하고, 정기 등록 안의 종류를 `recurringKind: "expense" | "income"`(기본 `"expense"`)로 더한다. 기존 고정지출 사용자의 흐름은 한 번 더 누르지 않아도 같다.
- 수입 일정은 「매월 N일」 입력(1일부터 31일)과 「말일」 스위치로 받는다. 말일을 켜면 일자 입력을 비활성화하고 안내 문구로 「달마다 마지막 날에 기록돼요」 를 보인다. 31일 같은 짧은 달 보정 안내 「없는 날짜는 그달 말일에 기록돼요」 도 보인다.
- 종류를 바꾸면 카테고리와 이름·일자·말일을 초기화한다(기존 규칙과 같다).

## 작업 항목

### 1. 정기 등록 선택과 등록 분기

`AddTransactionDialog.tsx`: 세 번째 라디오 이름을 「정기 등록」 으로 바꾸고, 선택되면 「지출」·「수입」 라디오 그룹(`aria-label="정기 등록 종류"`)을 보인다. 수입이면 `createRecurringIncomeWrapper`가 `createRecurringIncomeAction`을 부르고 성공 토스트는 「정기 수입이 등록되었습니다」 다. CTA는 「정기 지출 추가」·「정기 수입 추가」 다.

### 2. 수입 일정 입력

`TransactionFormFields.tsx`: `recurringKind` prop을 받는다. 수입이면 INCOME 카테고리만 보이고, 일자 입력 범위 1~31과 말일 스위치(`name="lastDay"`)를 보인다. 지출이면 지금과 같다.

### 3. 저장 버튼 안내

`transaction-form-readiness.ts`: 입력에 선택 값 `recurringKind`(기본 `"expense"`), `lastDay`(기본 `false`)를 더한다. 이 함수를 부르는 `EditTransactionDialog.tsx`는 고치지 않아도 지금처럼 동작한다. 수입은 말일이면 일자 검사를 건너뛰고, 아니면 1일부터 31일을 요구한다. 안내 문구 키 `incomeDayOfMonth`를 더한다.

### 4. 테스트

- `frontend/src/__tests__/components/transactions/dialogs/AddTransactionDialog.test.tsx`: 정기 등록 안의 「지출」·「수입」 은 바깥 거래 종류 라디오와 이름이 같으므로 `getByRole("radiogroup", { name: "정기 등록 종류" })` 안에서 찾는다. 정기 등록 → 수입 선택 시 INCOME 카테고리만 보임, 31일·말일 등록이 올바른 `schedule`로 action을 부름, 지출은 기존 action을 부름.
- `frontend/src/__tests__/components/transactions/TransactionFormFields.test.tsx`: 말일 스위치가 일자 입력을 끈다.
- `frontend/src/__tests__/lib/client/transaction-form-readiness.test.ts`: 수입 31일 통과, 32일 안내, 말일 통과, 지출 29일은 기존처럼 안내.

### 5. 사용자 흐름 문서

`frontend/docs/flow.md`의 거래 추가 흐름에 정기 등록과 수입·지출 분기, 수입 일정 규칙을 반영한다.

## 검증

```bash
# cwd: <repo root>
cd frontend && pnpm test src/__tests__/components/transactions src/__tests__/lib/client/transaction-form-readiness.test.ts
cd frontend && pnpm tsc --noEmit && pnpm lint && pnpm lint:md && pnpm test
```

## 변경 파일

| 파일 | 변경 |
| --- | --- |
| `frontend/src/components/transactions/dialogs/AddTransactionDialog.tsx` | 수정 |
| `frontend/src/components/transactions/forms/TransactionFormFields.tsx` | 수정 |
| `frontend/src/lib/client/transaction-form-readiness.ts` | 수정 |
| `frontend/src/__tests__/components/transactions/dialogs/AddTransactionDialog.test.tsx` | 수정 |
| `frontend/src/__tests__/components/transactions/TransactionFormFields.test.tsx` | 수정 |
| `frontend/src/__tests__/lib/client/transaction-form-readiness.test.ts` | 수정 |
| `frontend/docs/flow.md` | 수정 |
