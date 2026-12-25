# 지출 환급액 기술 설계

[스펙](spec.md)의 환급액을 지출 행의 칸으로 저장하고, 합계는 모두 결제 금액에서 환급액을 뺀 값으로 낸다.

## 요구사항 연결

| ID | 해결 방법 |
| --- | --- |
| REQ1 | `expenses` 에 `refund_amount`, `refunded_on` 을 더한다. `amount` 와 `date` 의 뜻은 그대로다. |
| REQ2 | 지출을 더하는 쿼리와 화면을 [금액을 읽는 곳](#금액을-읽는-곳) 표대로 바꾼다. |
| REQ3 | 수정 요청의 값을 모두 적용한 뒤 `0 <= refundAmount <= amount` 를 검사한다. 어긋나면 400 과 함께 전체를 되돌린다. |
| REQ4 | 환급액 한 칸에 받은 총액을 저장한다. 0 을 받으면 날짜를 NULL 로 바꾼다. |
| REQ5 | 응답의 `netAmount` 를 목록 금액, 하루 합계, 필터, 정렬에 쓴다. |
| REQ6 | `expense_revisions` 에 고치기 전 환급액을 남기고 시각 당시 합계 SQL 이 읽는다. |
| REQ7 | 지출 수정 이벤트의 조건에 "환급액이 줄었다" 를 더하고, 날짜 조건은 연월이 바뀐 때로 좁힌다. 환급액이 늘기만 한 수정은 이벤트를 내지 않는다. |
| REQ8 | 환급 검사는 지출의 출처와 예산 제외를 보지 않는다. 예산 대상 조건은 바꾸지 않는다. |
| REQ9 | MCP 도구의 입력과 출력, 목록 파일의 칸, 스킬의 계산 스크립트를 한 PR 에서 바꾼다. |
| REQ10 | 새 칸은 기본값 0 과 NULL 로 더한다. 마이그레이션에 `UPDATE` 를 넣지 않는다. |

## 책임과 경계

| 소유자 | 책임 |
| --- | --- |
| `expense` | 환급액의 저장, 검증, 이력을 맡는다. 실부담액은 저장하지 않고 엔티티의 `getNetAmount()` 가 계산한다. [지출 서비스](../../../backend/src/main/java/com/bifos/accountbook/expense/application/service/ExpenseService.java) |
| `dashboard` | 실부담액 합계 식을 한 메서드 `netAmount(QExpense)` 로 두고 모든 지출 합계 쿼리가 쓴다. 예산 대상 조건 `budgetTarget` 은 바꾸지 않는다. [합계 쿼리](../../../backend/src/main/java/com/bifos/accountbook/dashboard/infra/repository/impl/DashboardRepositoryImpl.java) |
| 웹 | 서버가 준 `netAmount` 를 쓰고 빼기를 다시 하지 않는다. 입력 창의 검증만 화면에서 먼저 한다. |
| 플러그인 | 서버의 값을 목록 파일에 옮긴다. 계산 스크립트는 지출이면 `netAmount`, 수입이면 `amount` 를 더한다. |

## 인터페이스와 데이터

### 마이그레이션

Flyway 파일 하나(`V20261225_1200`)로 아래 칸을 더한다. 테스트의 H2 와 운영의 MySQL 이 모두 읽도록 `ADD COLUMN` 하나에 괄호로 묶는다.

```sql
ALTER TABLE expenses
  ADD COLUMN (
    refund_amount DECIMAL(12, 2) NOT NULL DEFAULT 0,
    refunded_on   DATE           NULL
  );

ALTER TABLE expense_revisions
  ADD COLUMN refund_amount DECIMAL(15, 2) NOT NULL DEFAULT 0;
```

- 이미 있는 이력 줄은 환급이 없던 때의 값이므로 0 이 맞다.
- `refunded_on` 은 합계에 쓰지 않으므로 이력에 남기지 않는다.
- 엔티티 필드는 `BigDecimal refundAmount`(빌더 기본값 0), `LocalDate refundedOn` 이다.

### API

`POST /expenses`, `PUT /expenses/{uuid}` 요청에 선택 필드 둘을 더한다. 주소와 권한, 연동 토큰 허용 목록은 바꾸지 않는다.

| 요청 필드 | 형식 |
| --- | --- |
| `refundAmount` | 0 이상, 정수 10자리와 소수 2자리까지 |
| `refundedOn` | `YYYY-MM-DD`, 한국 시간 오늘까지 |

| 보낸 값 | 결과 |
| --- | --- |
| 둘 다 없음 | 등록이면 환급 없음, 수정이면 저장된 값을 유지 |
| `refundAmount: 0` | 환급액 0, 날짜 NULL. `refundedOn` 을 함께 보내면 400 |
| 0보다 큰 `refundAmount` 와 `refundedOn` | 둘 다 저장 |
| 0보다 큰 `refundAmount` 만 | 저장된 환급액과 같으면 날짜를 유지하고, 다르면 한국 시간 오늘로 저장 |
| `refundedOn` 만 | 저장된 환급액이 0보다 크면 날짜만 바꾸고, 0이면 400 |

- 저장된 환급액과 비교할 때는 `compareTo` 를 쓴다.
- 환급액이 결제 금액보다 크면 새 오류 `INVALID_REFUND_AMOUNT`(400, `E005`, "환급액은 결제 금액보다 클 수 없습니다")를 쓴다. 번호가 이미 쓰였으면 다음 번호로 한다. 날짜 오류는 `INVALID_EXPENSE_DATE` 를 쓴다.
- 환급받은 날짜가 결제한 날짜보다 일러도 막지 않는다. 결제한 날짜를 나중에 고칠 때 서로 걸리지 않게 하려는 것이다.
- 지출 응답(목록, 단건, 등록, 수정)에 `refundAmount`, `refundedOn`(없으면 `null`), `netAmount` 를 더한다. `amount` 는 결제 금액 그대로다.

### 금액을 읽는 곳

아래 표의 코드 밖에서 지출의 `amount` 를 더하거나 비교하는 새 코드가 있는지 구현을 시작할 때 다시 검색한다. 백엔드는 PR 1 에서 다시 검색했고 더할 자리가 없었다.

| 자리 | 지금 읽는 값 | 바꿀 내용 |
| --- | --- | --- |
| 백엔드 `DashboardRepositoryImpl` 의 카테고리 합계(현재, 이전 기간)와 전체 지출 합계 | `expense.amount.sum()` 과 그 정렬 | 합계와 정렬 모두 실부담액 |
| 같은 파일의 예산 합계, 생활비 합계, 예산 항목 합계, 예산 대상 카테고리 합계 | `expense.amount.sum()` | 실부담액. 고르는 조건은 그대로 |
| 같은 파일의 구성원별 하루 합계, 월별 추이 | `expense.amount.sum()` | 실부담액 |
| 같은 파일의 시각 당시 합계 `BUDGET_TOTAL_AS_OF_SQL` | `COALESCE(r.amount, e.amount)` | `COALESCE(r.amount, e.amount) - COALESCE(r.refund_amount, e.refund_amount)` |
| 백엔드 `ExpenseJpaRepository.sumAmountByFamilyUuidAndDateBetween`(예산 알림) | `SUM(e.amount)` | `SUM(e.amount - e.refundAmount)` |
| 백엔드 `ExpenseRevision.before`(지출 이력) | `amount` 복사 | `refundAmount` 도 복사. 수정, 삭제, 카테고리 이동이 모두 이 메서드를 쓴다 |
| 백엔드 `ExpenseService.updateExpense` 의 `budgetAffected` | 금액, 날짜, 카테고리, 예산 제외의 변화 | "환급액이 줄었다" 를 더한다. 날짜는 연월이 바뀌었는지만 본다. 웹이 시각을 0시로 바꿔 보내도 환급 때문에 알림이 생기지 않고, 같은 달 안의 이동은 월 합계를 바꾸지 않는다 |
| 백엔드 `DashboardService`, `MonthlyGoalService`, `BudgetAlertService` | 위 쿼리의 결과 | 코드 변경 없음. 남은 예산, 비율, 전월 차이, 목표 진행이 따라 바뀐다 |
| 백엔드 `RecurringExpenseGenerator` | 설정 금액으로 지출 생성 | 변경 없음. 환급은 기본값 0 |
| 할부 | 지출을 만들지 않음 | 변경 없음 |
| 웹 `TransactionRow` | `amount` | 지출은 `netAmount`. 환급이 있으면 "69,200원 중 49,200원 환급" 을 덧붙임 |
| 웹 `transaction-service` 의 하루 합계와 금액 필터 | `amount` | 지출은 `netAmount`. 수입은 `netAmount` 가 없으므로 `amount` |
| 웹 `AnalyticsTopExpenses`(큰 지출) | `amount` 의 정렬, 표시 | `netAmount` |
| 웹 `DayTransactionList`(달력) | 지출은 `TransactionRow` 로 표시, 합계는 수입의 `amount` 만 계산 | 지출 표시만 `TransactionRow` 를 따라 바뀐다. 수입 합계는 그대로 |
| 웹 `dashboard-service` 의 `getRecentExpenses` | `amount` | 부르는 화면이 없지만 `netAmount` 로 맞춘다 |
| 웹의 달력 칸, 예산, 분석 요약, 카테고리 요약, 추이 | 서버 합계 | 변경 없음 |
| MCP `list_expenses`, `get_expense`, 목록 파일 | `amount` | `amount` 는 결제 금액으로 두고 `refundAmount`, `refundedOn`, `netAmount` 를 더함 |
| MCP 스킬의 카테고리 합계, 월 리포트, 월말 리뷰 스크립트 | 파일의 `amount` | 지출은 `netAmount`. 0원도 허용한다. 예산 제외 합계, 줄일 금액, 뺀 거래도 같다. `reductions_for` 는 `base` 가 0 이면 나누지 않고 `categories` 를 비운 채 `reason` 만 남긴다 |
| MCP 화면 가져오기의 중복 대조, 삭제 확인 | `amount` 가 같은지 | 변경 없음. 카드 내역과 같은 값은 결제 금액이다 |
| MCP 예산 요약, 월 목표, 브리핑 줄 | 서버 합계 | 변경 없음 |
| 주간 비교, CSV 내보내기 | 없음 | 이 저장소에 해당 기능이 없다 |

### 웹

- 지출 등록과 수정 창의 금액 아래에 "환급받은 금액(선택)" 을 둔다. 0보다 크면 "환급받은 날짜" 를 보인다. 환급액을 바꾸면 날짜를 한국 시간 오늘로 채우고 사용자가 고칠 수 있다. 창을 열 때의 금액으로 되돌리면 날짜도 되돌린다. 브라우저 시간대로 오늘을 구하지 않는다. 수입과 정기 등록에는 보이지 않는다.
- 수정 창은 환급액이나 환급 날짜가 창을 열 때와 달라진 경우에만 환급 값을 보낸다. 환급액을 비웠으면 `refundAmount: 0` 만, 0보다 크면 두 값을 함께 보낸다. 창을 연 사이 다른 사람이 적은 환급을 지우지 않게 하려는 것이다. 등록 창은 0보다 클 때만 보낸다.
- 결제한 날짜도 사용자가 바꾼 경우에만 보낸다. 지금은 늘 보내서 환급만 적어도 거래 시각이 0시로 바뀐다. 수입 수정은 이 기능의 범위가 아니라 그대로 둔다.
- 응답 스키마는 새 필드를 선택으로 받고, 없으면 `refundAmount` 는 0, `refundedOn` 은 `null`, `netAmount` 는 `amount` 로 채운다.
- 환급액이 결제 금액보다 크면 저장 버튼을 막고 이유를 보인다. 지금 있는 `getMissingField` 에 이 경우와 환급받은 날짜가 빈 경우를 더한다.
- 창을 연 사이 저장된 환급액이 늘어 백엔드가 400 으로 거절하면 수정 액션이 그 이유를 그대로 보인다. 지금은 모든 실패를 같은 문구로 바꾼다.
- `netAmount ?? amount` 를 고르는 함수 하나를 만들어 표의 웹 자리가 함께 쓴다. 수입은 `netAmount` 가 없어 `amount` 를 쓴다.

### MCP

- `create_expense`, `update_expense` 에 선택 입력 `refundAmount`(0 이상 정수), `refundedOn` 을 더한다. `update_expense` 는 둘 중 하나만 보내도 바꿀 값이 있는 것으로 본다.
- 목록 파일의 지출 행에 `refundAmount`, `refundedOn`, `netAmount` 를 더한다. 목록과 단건 조회, 등록과 수정의 응답도 같은 필드를 준다. 서버 응답에 새 필드가 없으면 어디서나 0, `null`, `amount` 로 채워 되돌린 백엔드와도 동작하게 한다.
- 지금 클라이언트는 400 의 이유를 버리고 같은 안내만 낸다. 오류 응답의 `code` 가 `E005` 면 "환급액은 결제 금액보다 클 수 없습니다" 로 안내한다. 도구의 오류 코드는 `ACCOUNTBOOK_BAD_REQUEST` 그대로다.
- `SKILL.md` 에 환급은 수입으로 등록하지 않고 원래 지출을 찾아 `update_expense` 로 적으며, 더 받았으면 합계로 고친다는 안내를 쓴다. 화면 가져오기는 일별 합계를 검증하려고 보험금 입금도 수입으로 등록하므로, 환급을 적은 뒤와 화면을 등록한 뒤에 같은 돈이 수입과 환급에 함께 있는지 보고, 있으면 그 수입을 지울지 묻는다.

## 실패와 일관성

- 수정은 지금처럼 가족 잠금, 지출 잠금, 이력 저장, 값 변경 순서다. 환급만 고쳐도 이력 한 줄이 남는다.
- 결제 금액과 환급액을 함께 고치면 둘 다 바꾼 뒤에 검사한다. 순서에 따라 맞는 요청이 거절되지 않는다.
- 웹이 오래되어 `refundAmount` 를 보내지 않으면 저장된 환급을 유지한다.
- 배포는 백엔드, 플러그인, 웹 순서다. 플러그인이 `netAmount` 를 읽기 전에 웹에서 환급을 적으면 월 리포트의 파일 합계와 서버 합계가 어긋난다.

### 되돌리는 방법

1. 웹, 플러그인, 백엔드 순서로 이전 버전을 배포한다. 칸은 지우지 않는다. 기본값이 있어 이전 백엔드도 지출을 저장한다.
2. 합계는 결제 금액 기준으로 돌아간다. 저장한 환급액과 날짜는 남는다.
3. 이전 백엔드의 이력 줄은 환급액이 0 으로 남는다. 백엔드를 되돌리면 [지출 이력 절차](../../../backend/src/main/java/com/bifos/accountbook/expense/domain/entity/ExpenseHistoryGuarantee.java)대로 이력 보장을 멈추고, 다시 배포한 뒤 새 시각으로 시작한다.
4. 다시 배포하기 전에 `refund_amount > amount` 인 지출을 조회한다. 이전 백엔드가 결제 금액을 줄인 경우다. 자동으로 고치지 않고 사용자에게 확인받는다.

## 검증 전략

| 경계 | 확인할 결과 |
| --- | --- |
| 지출 서비스 통합 테스트(H2) | API 표의 모든 경우, 전액 환급, 초과 거절, 결제 금액을 환급액보다 작게 고칠 때 거절, 두 금액을 함께 고칠 때 성공. 거절된 수정은 이력도 남기지 않는다 |
| 합계 테스트(H2) | 환급이 있는 지출 하나로 표의 백엔드 합계를 모두 확인한다. 정기 지출이 만든 지출은 예산 합계에 영향이 없다 |
| 시각 당시 합계 테스트(H2, MySQL) | 환급 전 시각과 뒤 시각의 합계, 환급 뒤 삭제한 지출의 삭제 전 합계 |
| 예산 알림 통합 테스트 | 환급을 늘리면 알림이 없다. 12시 지출을 0시로 보내며 환급을 늘려도 알림이 없다. 환급을 줄여 처음으로 한도를 넘으면 알림이 생기고, 같은 단계의 알림이 이미 있으면 생기지 않는다 |
| 마이그레이션 | 기존 지출이 있는 DB 에 적용해 금액, 날짜, `updated_at` 이 같은지 본다. `scripts/check-migrations-mysql.sh` 를 돌린다 |
| 웹 단위 테스트 | 환급을 바꾸지 않은 수정은 환급 값과 날짜를 보내지 않는지, 새 필드가 없는 응답, 목록 표시, 하루 합계, 필터, 큰 지출 순서. 수입은 지금과 같다 |
| 플러그인 테스트 | 도구 입력, 새 필드가 없는 서버 응답, 목록 파일, 실부담액 0원, 한도를 넘긴 줄의 실부담액 합이 0원인 월말 리뷰, 스크립트 합계와 서버 합계의 일치 |

확인할 예외:

- REQ1: 환급액이 늘어난 수정에서 날짜를 생략하면 오늘로 바뀌고, 설명만 고친 수정에서는 날짜가 그대로다.
- REQ3: 소수 금액에서 결제 금액과 환급액이 같을 때 저장된다.
- REQ7: 환급액을 늘리면서 카테고리도 바꾸면 카테고리 변화 때문에 예산을 검사한다. 지금 규칙을 따른 것이다.
- REQ9: 환급이 있는 지출을 삭제할 때 확인 값은 결제 금액이다.

## 결정

| ID | 결정 | 답 | 누가 | 근거 |
| --- | --- | --- | --- | --- |
| DECISION9 | 환급을 저장할 자리 | 별도 테이블 대신 지출의 칸으로 둔다. | 코디네이터 대리 2026-12-25 | 총액 하나만 필요하다. 합계 쿼리마다 조인을 더하지 않고 이력과 잠금도 그대로 쓴다. |
| DECISION10 | 실부담액을 저장할지 | 저장하지 않고 계산한다. | 코디네이터 대리 2026-12-25 | 결제 금액과 어긋날 수 있는 값을 만들지 않는다. |
| DECISION11 | DB 의 상한 제약 | `refund_amount <= amount` 제약은 두지 않고 서비스에서 검사한다. | 코디네이터 대리 2026-12-25 | 되돌린 백엔드가 결제 금액을 줄일 때 DB 오류로 500 이 나지 않게 한다. |
| DECISION12 | PR 을 나누는 방식 | 백엔드, 플러그인, 웹으로 나눈다. | 코디네이터 대리 2026-12-25 | 저장소의 기본은 API 변경을 PR 하나로 내는 것이다. 이번 필드는 모두 선택이고 기존 응답의 뜻이 같아 중간 상태에서도 기존 화면이 동작한다. |

## PR 나눔

| 번호 | 이름 | 맡는 요구사항 | 앞 PR |
| --- | --- | --- | --- |
| 1 | 환급 저장과 합계(백엔드) | REQ1, REQ2, REQ3, REQ4, REQ6, REQ7, REQ8, REQ10 | - |
| 2 | 환급 MCP 도구와 리포트(플러그인) | REQ9 | 1 |
| 3 | 환급 입력과 표시(웹) | REQ1, REQ3, REQ4, REQ5 | 1, 2 |

이 기능을 먼저 하고 [고정비 주기](../fixed-cost-cycles/design.md#pr-나눔)를 나중에 한다. 겹치는 파일은 그 문서에 적었다.

### PR 마다 고칠 파일

- PR 1: 새 마이그레이션, `Expense`, `ExpenseRevision`, `CreateExpenseRequest`, `UpdateExpenseRequest`, `ExpenseResponse`(만드는 메서드 둘 다), `ExpenseService`, `ExpenseJpaRepository`, `DashboardRepositoryImpl`, `ErrorCode` 와 테스트. 문서는 [백엔드 스키마](../../../backend/docs/data-schema.md), [ADR-B26](../../../backend/docs/adr/ADR-B26-monthly-budget-is-total.md), [ADR-B31](../../../backend/docs/adr/ADR-B31-expense-revisions.md), [월말 리뷰 설계](../spending-review/design.md)의 합계와 이력 설명을 고친다.
- PR 2: `plugin/src/client.ts`, `plugin/src/tools.ts`, `connector.json`, 스킬의 `SKILL.md`(본문 상한 8,000자 안에서 겹치는 문장을 줄인다), `category-totals.md`, `monthly-report.md`, `month-end-review.md`, [도구 계약](../../../plugin/docs/contracts/mcp-tools.md), [용어집](../../../plugin/docs/glossary.md), [제품 요구사항](../../../plugin/docs/prd.md), [월 리포트 스펙](../../../plugin/docs/features/monthly-report/spec.md), [흐름](../../../plugin/docs/flow.md)의 링크, `README.md`, 버전과 `CHANGELOG.md`, `dist` 와 테스트. 목록 파일의 칸은 도구 계약이 가지므로 [플러그인 스키마](../../../plugin/docs/data-schema.md)는 바뀌지 않는다.
- PR 3: `types/expense.ts`, `types/transaction.ts`, `lib/schemas/responses/transaction.ts`, 지출 등록과 수정 액션, `expense-service.ts`, `TransactionFormFields.tsx`, `AddTransactionDialog.tsx`, `EditTransactionDialog.tsx`, `transaction-form-readiness.ts`, 금액 표의 웹 파일과 테스트. 문서는 웹 기능 문서의 [거래 입력](../../../frontend/docs/features/transaction-entry/design.md), [거래 목록](../../../frontend/docs/features/transaction-list/design.md), [분석](../../../frontend/docs/features/analytics/design.md)과 [용어집](../../../frontend/docs/glossary.md)을 고친다.
