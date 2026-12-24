# MCP 도구 계약

소비자: `accountbook-api` 스킬을 따르는 에이전트, 도구를 직접 부르는 fos-assistant

도구 목록과 정책은 [connector.json](../../connector.json), 입력 스키마의 정본은 [tools.ts](../../src/tools.ts) 다.
화면 가져오기 도구는 [화면 가져오기 계약](screenshot-import.md), 카드 내역 도구는 [카드 거래 가져오기 계약](card-transactions.md)이 따로 갖는다.

Hermes(에이전트 실행 환경)에서는 서버 이름 `accountbook` 을 사용해 `mcp__accountbook__<도구>` 로 노출한다.
`list_`, `get_`, `preview_` 로 시작하는 도구는 읽기 전용으로 표시한다. 기록을 바꾸는 도구는 `create_`, `update_`, `delete_`, `submit_`, `confirm_` 이다.

## 가족과 카테고리

- 가족은 선택 입력 `familyUuid`, 거래 대상은 `transactionUuid` 로 지정한다. UUID 는 조회 결과에서 고른다.
- 가족 목록은 `{ families, defaultFamilyUuid }`, 카테고리는 `{ uuid, name, type, excludeFromBudget }[]` 를 반환한다.
- 카테고리의 `type` 은 `EXPENSE` 또는 `INCOME` 이며, `type` 과 boolean `excludeFromBudget` 은 API 응답에 반드시 있어야 한다. 없으면 `ACCOUNTBOOK_INVALID_RESPONSE` 다.
- 가족별 기본 카테고리는 지출 「미분류」와 수입 「기타 수입」이다. 이름이나 UUID 를 생략하면 기본 카테고리를 자동 선택하지 않는다.

카테고리는 UUID 와 이름 가운데 하나 이상으로 고른다. 둘을 함께 받으면 같은 카테고리를 가리킬 때만 쓰고, 다르면 `ACCOUNTBOOK_CATEGORY_SELECTION` 을 반환한다.
지출은 `EXPENSE`, 수입은 `INCOME` 카테고리에서만 찾는다. 다른 종류를 선택하면 변경 요청 없이 `ACCOUNTBOOK_CATEGORY_SELECTION` 과 해당 종류의 이름 목록을 반환한다.

## 결제수단

결제수단은 가족이 함께 쓰는 카드, 계좌 같은 이름이며 지출에만 있다. 이름만 받고, 같은 이름인지는 가계부 서버가 정한다([결제수단 설계](../../../docs/features/payment-method/design.md)).

- `list_payment_methods` 는 삭제하지 않은 결제수단을 `{ uuid, name }[]` 로 이름순으로 반환한다.
- `create_expense`, `update_expense`, `list_expenses` 는 `paymentMethodName` 을 받는다. 공백을 정리한 뒤 1~50자다.
- 대소문자와 연속 공백만 다른 이름은 같은 결제수단이다.
- 등록과 수정은 서버의 추가 API 로 이름을 UUID 로 바꾼 뒤 지출을 보낸다. 있으면 그것을 쓰고, 삭제한 이름이면 되살리고, 없으면 만든다. 새로 만들었을 때만 결과에 `paymentMethodCreated: true` 가 있다.
- 카테고리를 고르지 못하면 결제수단을 추가하지 않는다. 결제수단 추가가 실패하면 지출을 보내지 않는다. 추가는 다시 불러도 안전하므로 이때의 연결 실패와 5xx 는 `ACCOUNTBOOK_OUTCOME_UNKNOWN` 이 아니라 조회와 같은 오류다.
- 결제수단을 새로 만든 뒤 지출 요청이 실패하면 결제수단은 남는다. 다시 부르면 있는 것으로 나오므로 이 오류의 `error` 옆에 `paymentMethodCreated: true` 를 둔다.
- `update_expense` 는 `clearPaymentMethod: true` 로 결제수단을 비운다. `paymentMethodName` 과 함께 보내면 `ACCOUNTBOOK_INVALID_INPUT` 이다.
- 조회는 결제수단을 만들지 않는다. `list_expenses` 에 목록에 없는 이름을 주면 `ACCOUNTBOOK_PAYMENT_METHOD_NOT_FOUND` 와 고를 수 있는 이름을 반환한다. 삭제한 결제수단으로는 거를 수 없다.

## 목록

목록은 `startDate`, `endDate`(유효한 `YYYY-MM-DD`), `limit`(1~100, 기본 20), `page`(0부터), `output` 을 받는다. 지출은 `paymentMethodName` 으로 거를 수 있고 파일 출력에도 적용된다.

`output` 은 `inline`(기본) 또는 `file` 이다. `inline` 은 한 페이지의 `items`, `totalElements`, `totalPages`, `currentPage` 를 반환한다.
거래 응답은 REST API 의 `data` 를 MCP text JSON 으로 전달한다.

지출의 금액은 목록, 단건 조회, 등록과 수정 결과에서 같은 뜻이다.

| 필드 | 의미 |
| --- | --- |
| `amount` | 결제 금액. 환급을 적어도 바뀌지 않는다 |
| `refundAmount` | 돌려받은 금액의 합계. 없으면 0 이다 |
| `refundedOn` | 마지막으로 환급받은 날짜(`YYYY-MM-DD`). 없으면 `null` 이다 |
| `netAmount` | 실부담액. 서버가 `amount` 에서 `refundAmount` 를 뺀 값이다 |

환급 필드가 없던 백엔드로 되돌리면 도구가 `0`, `null`, `amount` 로 채운다.

지출의 `paymentMethodUuid`, `paymentMethodName` 은 결제수단이며 없으면 `null` 이다. 삭제한 결제수단도 이름이 나온다. 이 필드가 없던 백엔드로 되돌리면 도구가 `null` 로 채운다.

### 목록 파일

`file` 은 `startDate`, `endDate` 가 필수이며 `limit`, `page` 와 관계없이 기간 전체를 페이지당 100건으로 읽는다.
최대 10,000건과 100페이지까지 허용하며, 페이지 누락·중복·건수 변화·범위 밖 날짜는 파일 생성 전에 거절한다.

응답은 `{ file, count, from, to, columns }` 뿐이며 거래 내용은 포함하지 않는다. `from`, `to` 는 요청의 시작일과 종료일이다.
합계와 통계는 모델이 `execute_code` 스크립트로 파일을 읽어 계산한다. 코드 실행 도구가 없으면 계산할 수 없다고 안내한다.

파일은 한 줄에 거래 하나를 담은 JSONL 이다.

| 칸 | 의미 |
| --- | --- |
| `uuid`, `date`, `description`, `userUuid` | 거래의 값 그대로 |
| `amount` | 원 단위 양의 안전 정수. 소수 금액은 반올림 없이 거절한다 |
| `categoryUuid`, `categoryName` | 이름을 찾지 못한 카테고리는 `categoryName: null` 이다 |
| `recurringExpenseUuid` | 지출만. 그 기록을 만든 반복지출이며 직접 등록했으면 `null` 이다 |
| `excludeFromBudget` | 거래 자체의 예산 제외 표시. 수입에 값이 없으면 `false` 다 |
| `categoryExcludeFromBudget` | 지출만. 그 카테고리의 예산 제외 표시이며 카테고리 목록에 없으면 `false` 다 |
| `countsTowardBudget` | 지출만. 아래 [예산 대상 판정](#예산-대상-판정)의 결과 |
| `refundAmount`, `refundedOn`, `netAmount` | 지출만. 뜻은 위 [목록](#목록)의 표와 같다. 두 금액은 원 단위 정수이며 0 일 수 있다 |
| `paymentMethodName` | 지출만. 결제수단 이름이며 없으면 `null` 이다 |

지출의 합계는 `netAmount`, 수입의 합계는 `amount` 로 낸다. 서버의 예산 합계도 실부담액이다.

응답에 없는 필수 거래 필드는 오류로 처리한다. 토큰과 서비스 오류 원문은 파일에 쓰지 않는다.

파일의 이름과 보관은 다음과 같다.

- 파일명은 `list_expenses-UTC시각-무작위UUID.jsonl` 또는 `list_incomes-UTC시각-무작위UUID.jsonl` 이며, 시각의 콜론과 소수점은 하이픈으로 바꾼다.
- 경로와 이름을 입력으로 받지 않고 배타 생성(`O_CREAT|O_EXCL`, 권한 `0600`)한다.
- 쓰기 전에 그 디렉터리에서 같은 이름 형식의 일반 파일 중 수정 시각이 24시간보다 오래된 것만 지운다.
- 출력 디렉터리는 실행 환경이 미리 준비한다. 빈 설정 또는 쓰기 실패는 `ACCOUNTBOOK_OUTPUT_UNAVAILABLE` 로 거절한다.

### 예산 대상 판정

지출 한 건은 거래의 `excludeFromBudget`, 카테고리의 예산 제외, 반복지출 생성(`recurringExpenseUuid` 가 있음) 셋이 모두 아닐 때만 예산 대상(`countsTowardBudget: true`)이다.

- 가계부 서버의 예산 합계 규칙([ADR-B26](../../../backend/docs/adr/ADR-B26-monthly-budget-is-total.md))과 같다. 거래 행의 「예산 제외」 표시(거래 OR 카테고리)와는 반복지출 생성분만큼 다르다.
- 예산 항목의 사용액은 다른 규칙이다. 항목 카테고리의 지출에서 거래의 `excludeFromBudget` 만 뺀다([ADR-B25](../../../backend/docs/adr/ADR-B25-budget-items.md)).
- 근거는 [ADR-P07](../adr/ADR-P07-budget-scope-row-flag.md) 이다.

## 등록과 수정

- 등록은 양수 `amount`(정수 최대 10자리, 소수 최대 2자리), `date`(시간대 없는 `LocalDateTime`), 카테고리를 받는다.
- `description` 은 최대 1000자이며, 지출만 `excludeFromBudget` 을 받는다.
- 지출은 `refundAmount`(0 이상 정수)와 `refundedOn`(`YYYY-MM-DD`)도 받는다. 수정은 둘 중 하나만 보내도 된다. 생략했을 때와 0 을 보냈을 때의 결과는 [지출 환급액 설계](../../../docs/features/expense-reimbursement/design.md#api)를 따른다.
- 환급액이 결제 금액보다 크면 `ACCOUNTBOOK_BAD_REQUEST` 이고 `message` 가 그 이유를 알린다. 결제 금액을 환급액보다 작게 고칠 때도 같다.
- 지출은 [결제수단](#결제수단)도 받는다.
- 수정은 바꿀 필드만 받는다. 카테고리는 등록과 같은 규칙으로 고른다.
- 입력 스키마에서 수정과 삭제는 `confirmed: true` 가 필수다. 스킬은 사용자 확인 뒤 이 값을 전달하며, 도구는 부르면 바로 실행된다.
- 반복지출에서 생성된 지출을 수정하면 그 기록 하나만 바뀌고 반복지출 설정은 그대로다. 설정은 `update_recurring_expense` 로 고친다.

## 삭제

삭제는 대상 재조회와 사용자 확인 뒤에 한 건씩 부른다. 한 건의 `transactionUuid` 만 받으며 묶음 삭제는 제공하지 않는다.

- `date`, `amount`, `description`, `categoryName` 을 필수로 받아 삭제 직전 대조에 쓴다. 설명과 카테고리가 없으면 `null` 이다. 지출은 `recurringExpenseUuid` 도 필수로 받으며 직접 등록한 지출은 `null` 이다. 환급이 있는 지출도 `amount` 는 결제 금액이다.
- 도구는 DELETE 직전에 같은 대상의 GET 응답을 받은 값과 대조한다. 카테고리 이름은 상세 응답의 `categoryUuid` 로 같은 가족의 현재 목록에서 확인한다.
- 하나라도 다르면 DELETE 없이 `ACCOUNTBOOK_DELETE_CONFIRMATION_MISMATCH` 를 반환한다. 복구 정책은 `recheck` 이며 재조회 후 다시 확인받는다.
- 대조용 값은 HTTP DELETE 본문으로 보내지 않는다.
- HTTP 2xx 응답의 `data` 가 없거나 `null` 이면 성공으로 처리한다. HTTP 204 도 성공으로 처리한다.
- 정책은 `WRITE/required`, `outbound: false`, `grant: false` 로 선언한다.

## 반복 설정

반복지출과 반복 수입의 설정은 거래 기록과 다른 자원이다. 두 설정 모두 등록과 삭제(종료) 도구는 없다. 반복 수입의 등록과 종료는 웹에서 한다.

### 반복지출

- `list_recurring_expenses` 는 선택 입력 `month`(`YYYY-MM`, 생략하면 이번 달)를 받아 `{ month, items, pendingConfirmations }` 를 반환한다.
- `month` 를 생략하면 응답의 `month` 는 `null` 이고, 가계부 서버가 정한 이번 달이 `generatedThisMonth` 의 기준이다.
- 결과에는 `pendingConfirmations` 도 있다. `month` 와 관계없이 오늘 확인할 수 있는 예정 건이며 예정일 순서다.
- 연동 토큰이 반복지출 경로를 허용받기 전에는 `ACCOUNTBOOK_FORBIDDEN` 이다.
- 사용자 식별자는 이름과 이어지지 않으므로 내보내지 않는다.
- 지출 기록의 `recurringExpenseUuid` 는 자동 기록이나 확인으로 그 기록을 만든 반복지출의 `uuid` 다. 직접 등록한 지출은 `null` 이다.

각 항목은 `uuid`, `name`, `amount`, `categoryUuid`, `categoryName`, `generatedThisMonth` 와 다음 칸이다. 예정일과 상태는 서버가 계산하며 뜻은 [고정비 납부 주기 설계](../../../docs/features/fixed-cost-cycles/design.md#api)를 따른다.

| 칸 | 값 |
| --- | --- |
| `dayOfMonth`, `lastDay` | 납부일 1~31과 말일 여부. 말일이면 `dayOfMonth` 는 31 이다 |
| `payMonths` | 내는 달 1~12의 오름차순 목록 |
| `recordMode` | `AUTO`(자동 기록) 또는 `CONFIRM`(확인하고 기록) |
| `dueDate` | 조회한 달의 예정일. 내지 않는 달이면 `null` 이다 |
| `monthStatus` | 조회한 달의 상태. `NOT_DUE`, `RECORDED`, `NOT_APPLIED`, `PENDING`, `SCHEDULED`, `MISSED` 가운데 하나다 |

확인 대기 한 건은 `recurringExpenseUuid`, `name`, `amount`(설정 금액), `categoryUuid`, `categoryName`, `yearMonth`(예정한 달), `dueDate` 다.

이 칸들이 없던 백엔드로 되돌리면 도구가 `null` 과 빈 `pendingConfirmations` 로 채운다. 기본값으로 채우지 않는 것은 확인 항목을 자동 기록으로 잘못 알리지 않기 위해서다. 그 백엔드는 매달 1~28일 자동 기록이 아닌 설정의 `dayOfMonth` 를 0 으로 주며, 도구는 그대로 전달한다.

`update_recurring_expense` 는 `recurringExpenseUuid` 와 `confirmed: true`, 바꿀 칸을 받는다.

- 바꿀 칸은 `name`(100자 이하), `amount`, `dayOfMonth`(1~31), `lastDay`, `payMonths`(1~12의 겹치지 않는 값 하나 이상), `recordMode`, 지출 카테고리 UUID 또는 이름이다.
- `lastDay: true` 와 `dayOfMonth` 를 함께 보내면 `ACCOUNTBOOK_INVALID_INPUT` 이다. 말일을 풀 때는 `dayOfMonth` 를 보낸다. 말일 설정에 `lastDay: false` 만 보내면 서버가 거절해 `ACCOUNTBOOK_BAD_REQUEST` 다.
- 이름, 금액, 카테고리는 바로 반영된다. 납부일, 내는 달, 기록 방식이 바뀌면 다음 날부터 적용되고 바꾸기 전의 확인 대기는 사라진다.
- 이미 기록된 지출은 바뀌지 않는다. 그 달 기록은 `update_expense` 로 따로 고친다.

`confirm_recurring_expense` 는 확인 대기 한 건을 고정지출로 기록하고 지출 기록을 반환한다.

- `recurringExpenseUuid`, `yearMonth`(예정한 달), `amount`(실제로 낸 금액), `confirmed: true` 가 필수다. `date`(`YYYY-MM-DD`)를 생략하면 예정일로 기록한다.
- 이미 기록했거나 기록한 지출을 지운 달(서버 코드 `RE003`)과 지금 확인할 수 없는 달(`RE004`)은 `ACCOUNTBOOK_BAD_REQUEST` 이고 `message` 가 그 이유를 알린다. 지운 달은 다시 확인할 수 없고 일반 지출로만 적는다.
- 위험도와 승인 값은 `create_expense` 와 같다.

### 반복 수입

- `list_recurring_incomes` 는 가족의 활성 반복 수입 설정을 읽는다. `month` 는 `YYYY-MM` 이며 생략하면 한국 시간 이번 달을 조회하고 반환 `month` 는 `null` 이다.
- 각 항목은 `uuid`, `name`, `amount`, `schedule`, `categoryUuid`, `categoryName`, 조회 월의 `processedForMonth` 를 담는다.
- `schedule` 은 `kind: DAY_OF_MONTH` 와 `dayOfMonth`(1~31), 또는 `kind: LAST_DAY` 와 `dayOfMonth: null` 을 반환한다.
- `update_recurring_income` 은 `recurringIncomeUuid`, `confirmed: true` 와 수정할 이름·금액·일정·카테고리 중 하나 이상을 받는다. 말일 일정 입력은 `{ "kind": "LAST_DAY" }` 다.
- 카테고리는 같은 가족의 `INCOME` 카테고리에서 찾는다. 수정 응답의 `processedForMonth` 는 한국 시간 이번 달 기준이다.

## 예산 요약

`get_budget_summary` 는 선택 입력 `familyUuid` 와 필수 `month`(`YYYY-MM`)를 받아 가계부의 `dashboard/budget-summary`, `budget-items`, `categories` 를 읽는다. 반환 형식은 다음과 같다.

```text
{ month, total: { spent, limit, remaining }, living: { spent, limit, remaining }, allocationExceeded,
  items: [{ uuid, name, limit, spent, remaining, categories: [{ uuid, name }] }] }
```

- `spent` 와 `limit` 은 0 이상의 유한한 숫자다. 서버가 숫자 문자열로 주면 숫자로 바꾸고, 아니면 `ACCOUNTBOOK_INVALID_RESPONSE` 다.
- `remaining` 은 남은 돈이다. 도구가 `limit` 에서 `spent` 를 빼서 넣으며, 넘게 썼으면 음수 그대로다.
- 한도를 정하지 않았으면 `remaining` 은 `null` 이다. 항목은 `limit` 이 0일 때, 예산과 생활비는 `total.limit` 이 0일 때다. 빼면 쓴 돈만큼 마이너스로 잘못 읽힌다.
- `total.limit` 이 0이면 월 예산이 없다. 이때 예산과 생활비의 한도를 판정하지 않는다.
- `total.limit` 이 0보다 크면 생활비 한도 0은 항목 한도가 월 예산을 다 차지한 「남은 한도 0」이고, `remaining` 은 쓴 돈만큼 음수다. 항목은 `limit` 이 0보다 클 때만 한도를 판정한다.
- `items` 순서는 서버 순서다. 항목 카테고리는 `budget-items` 의 `categoryUuids` 를 카테고리 목록 이름과 짝지으며 목록에 없으면 `name: null` 이다.
- `budget-summary` 의 항목이 `budget-items` 에 없으면 두 요청 사이에 항목이 바뀐 것이므로 `ACCOUNTBOOK_INVALID_RESPONSE` 다.
- 연동 토큰이 예산 경로를 허용받기 전이면 `ACCOUNTBOOK_FORBIDDEN` 이다.
- 지난달도 지금의 월 예산과 항목 구성으로 계산된다([ADR-B25](../../../backend/docs/adr/ADR-B25-budget-items.md)).

## 월 목표

월 목표, 목표 대비 진행, 시각 당시 합계와 브리핑 줄의 입력과 결과는 [월말 지출 리뷰 설계](../../../docs/features/spending-review/design.md#플러그인-도구)를 따른다. 형식을 정의한 코드는 [monthly-goals.ts](../../src/monthly-goals.ts) 다.

- 돈의 응답 값은 십진 문자열이다.
- `update_monthly_goals` 는 가족 UUID 와 한 달의 목표 전부를 받는다. 받은 인자의 현재 이름과 카테고리 상태를 검사하고 서버 버전으로 낡은 저장을 막는다.
- 월 목표 버전이 다르면 `ACCOUNTBOOK_GOAL_CHANGED` 를 반환하고, 검증한 현재 목표가 있으면 `details.current` 에 넣는다. 같은 가족과 달을 조회한 뒤 새 제안 여부를 확인한다.

## 오류

오류는 MCP `isError: true` 와 `{ error: { code, message } }` 로 반환한다. 화면 가져오기 오류의 추가 필드, 월 목표의 `details`, 결제수단을 만들었다는 `paymentMethodCreated` 는 `error` 옆에 놓인다.

입력 스키마 오류도 SDK 글이 아니라 `ACCOUNTBOOK_INVALID_INPUT` 으로 반환한다. fos-assistant 는 JSON 이 아닌 오류 글을 `unavailable` 로 기록하기 때문이다.

| 오류 코드 | 조건 |
| --- | --- |
| `ACCOUNTBOOK_UNAUTHORIZED` | 401. 가계부 설정에서 토큰 재발급과 fos-assistant 재등록 안내 |
| `ACCOUNTBOOK_FORBIDDEN` | 403 또는 접근할 수 없는 기본 가족 |
| `ACCOUNTBOOK_NOT_FOUND` | 404 |
| `ACCOUNTBOOK_BAD_REQUEST` | 나머지 HTTP 4xx |
| `ACCOUNTBOOK_UNAVAILABLE` | 조회, 카드 거래 미리보기나 결제수단 추가의 HTTP 5xx |
| `ACCOUNTBOOK_NETWORK` | 조회, 카드 거래 미리보기나 결제수단 추가의 연결, redirect, timeout 실패 |
| `ACCOUNTBOOK_OUTCOME_UNKNOWN` | 등록·수정·삭제 요청을 보낸 뒤의 연결 실패, HTTP 5xx, 읽을 수 없는 2xx 응답. 변경 결과 재조회 필요. 카드 거래 등록만 같은 입력을 다시 보낸다 |
| `ACCOUNTBOOK_CARD_TRANSACTION_CONFLICT` | 카드 거래 등록이 다른 요청과 겹쳐 저장되지 않음. 같은 입력을 다시 보낸다 |
| `ACCOUNTBOOK_INVALID_RESPONSE` | 조회, 카드 거래 미리보기나 결제수단 추가 응답의 JSON 또는 필수 구조를 확인할 수 없음 |
| `ACCOUNTBOOK_OUTPUT_UNAVAILABLE` | 파일 출력 설정이 비었거나 파일을 쓸 수 없음 |
| `ACCOUNTBOOK_OUTPUT_LIMIT` | 목록 파일 출력이 10,000건 또는 100페이지를 초과함 |
| `ACCOUNTBOOK_CONFIG` | 주소, 토큰, 기본 가족 설정 오류 |
| `ACCOUNTBOOK_INVALID_INPUT` | 도구 입력 검증 실패 |
| `ACCOUNTBOOK_DELETE_CONFIRMATION_MISMATCH` | 삭제 직전의 기록이 확인한 값과 다름. DELETE 없이 재조회와 다시 확인 필요 |
| `ACCOUNTBOOK_FAMILY_SELECTION`, `ACCOUNTBOOK_NO_FAMILY` | 가족 선택 필요 또는 가족 없음 |
| `ACCOUNTBOOK_CATEGORY_SELECTION` | 거래 종류에 맞는 카테고리가 없거나, 같은 종류 안에서 이름이 중복되거나, UUID 와 이름이 서로 다른 카테고리를 가리킴 |
| `ACCOUNTBOOK_PAYMENT_METHOD_NOT_FOUND` | 지출 목록을 거를 결제수단 이름이 목록에 없음. `message` 에 고를 수 있는 이름이 있다 |
| `ACCOUNTBOOK_GOAL_CHANGED` | 월 목표 버전이 다름 |
| `ACCOUNTBOOK_GOAL_CATEGORY_CHANGED` | 월 목표로 받은 카테고리와 현재 목록이 다름 |
| `ACCOUNTBOOK_GOAL_MONTH_NOT_EDITABLE`, `ACCOUNTBOOK_GOAL_CATEGORY_EXCLUDED` | 목표를 저장할 수 없는 달, 예산에서 제외한 카테고리 |
| `ACCOUNTBOOK_SUMMARY_LIMIT` | 화면 가져오기의 기존 기록 조회가 100페이지를 초과함 |
| `ACCOUNTBOOK_UNKNOWN_TOOL`, `ACCOUNTBOOK_INTERNAL` | 지원하지 않는 도구 또는 내부 처리 실패 |

`ACCOUNTBOOK_IMPORT_` 로 시작하는 오류는 [화면 가져오기 계약](screenshot-import.md#등록-결과)에 있다.

fos-assistant 가 도구 실행의 실패를 어떤 공통 어휘와 복구 어휘로 기록할지는 [connector.json](../../connector.json) 의 `errors` 가 정한다.
표에 없는 코드는 `unavailable` 이다. 결과를 모르는 것으로 기록하는 코드는 `ACCOUNTBOOK_OUTCOME_UNKNOWN` 하나다.

## 호환

- 도구를 더하거나 이름을 바꾸면 같은 변경에서 `connector.json` 의 `tools` 를 고친다. 선언하지 않은 도구는 거절된다.
- 도구 목록이 바뀐 판의 반영 방법은 [plugin 설치 계약](plugin-install.md#호환)을 따른다.
- 백엔드 경로가 배포되거나 연동 토큰에 허용되기 전에 플러그인이 먼저 나가면 그 도구는 `ACCOUNTBOOK_FORBIDDEN` 이다.
