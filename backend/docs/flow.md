# fos-accountbook-backend 사용자 흐름

> 핵심 사용자 시나리오별 흐름. API 엔드포인트 목록은 `data-schema.md` 참고.

---

## 1. 온보딩 (최초 가입)

```
소셜 로그인 (Google/Naver)
    │
    ▼
POST /auth/social-login → JWT 발급
    │
    ▼
POST /families → 가족 생성
    │  └─ 지출 카테고리 11개와 수입 카테고리 4개 자동 생성
    │     (삭제할 수 없는 기본 카테고리: 지출 미분류, 수입 기타 수입)
    │  └─ UserProfile.defaultFamilyUuid 자동 설정
    │
    ▼
가족 초대 링크 공유 (선택)
    │
    ├─ POST /invitations/families/{uuid} → 초대 링크 생성
    └─ 구성원이 GET /invitations/token/{token} → POST /invitations/accept
```

초대 하나로 한 사람만 들어온다. 수락은 초대 행과 가족 행을 차례로 잠근 뒤 확인하므로, 같은 링크를 동시에 수락하면 늦은 쪽이 400(I004)을 받는다. 삭제된 가족의 초대는 404(F001)다.

## 2. 지출 등록 ~ 예산 알림

```
POST /families/{familyUuid}/expenses
    │  body: { categoryUuid, amount, description, date }
    │
    ▼
ExpenseService.create()
    ├─ 카테고리 유효성 검증 (캐시)
    ├─ Expense 엔티티 저장
    └─ ExpenseCreatedEvent 발행
            │
            ▼  (트랜잭션 커밋 후, 비동기)
        BudgetAlertEventListener
            ├─ 월 예산 대비 예산 합계 비율 계산 (예산 합계는 「8. 예산 항목과 예산 요약」)
            ├─ 50% / 80% / 100% 초과 시 Notification 생성
            └─ 실패해도 지출 저장에 영향 없음
```

지출 수정은 금액, 거래 연월, 카테고리, 예산 제외 가운데 하나가 바뀌거나 환급액이 줄면 `ExpenseUpdatedEvent` 를 발행해, 바뀐 날짜가 속한 달을 같은 방식으로 검사한다.
설명이나 같은 달 안의 날짜만 고치거나 환급액을 늘리기만 하면 검사하지 않는다. 월 합계가 늘지 않기 때문이다.
단계는 반올림한 비율이 아니라 금액으로 비교한다. 검사는 가족 행을 잠그고 해, 지출이 동시에 저장돼도 같은 알림이 두 번 생기지 않는다.

## 3. 반복 지출 자동 기록과 확인

```
RecurringExpenseScheduler
    매일 KST 새벽 1시 → 모든 ACTIVE 설정
    서버 기동 직후     → 적용 시작일이 있는 설정만
        │
        ▼  (설정마다 트랜잭션 하나, RecurringExpenseGenerator)
가족 행 잠금 → 설정을 다시 읽음 → 한국 시간 오늘로 기록할 예정일 판단
        │
        ├─ 확인하고 기록하는 설정, 내지 않는 달, 예정일 전, 이미 기록한 달 → 넘어감
        ├─ 예외 → log.warn, 다음 설정으로 계속
        └─ 예정일로 Expense 저장 (RecurringExpenseRecorder)
        │
        ▼  (모든 설정 처리 뒤 가족마다)
RecurringExpenseCreatedEvent 발행 (트랜잭션 밖)
        │
        ▼
가족의 ACTIVE 구성원마다 Notification 생성 (RECURRING_EXPENSE_CREATED, userUuid = 구성원)
같은 업무 날짜에 만든 알림이 있으면 건너뜀

납부 예정 알림 (두 진입점 모두 자동 기록 뒤, 가족마다 트랜잭션 하나, RecurringExpenseDueNotifier)
        │
        ▼
가족 행 잠금 → 설정과 기록한 달을 읽음 → 새로 알릴 예정 건 판단
        │
        ├─ 새로 알릴 건 없음 → 알림을 건드리지 않고 끝냄
        ├─ 예외 → 표시와 알림을 함께 취소, log.warn, 다음 가족으로 계속
        └─ 설정에 보낸 달과 날짜 표시
           + ACTIVE 구성원마다 오늘의 RECURRING_EXPENSE_DUE 알림 생성 또는 메시지 갱신

구성원: POST /families/{familyUuid}/recurring-expenses/{uuid}/confirm
        │
        ▼
가족 행 잠금 → 설정, 기록 여부, 확인 대기 여부, 날짜 범위 확인
        → Expense 저장 (RecurringExpenseRecorder, 작성자 = 확인한 구성원)
```

두 경로는 지출에 `recurring_expense_uuid` 와 납부 달을 남긴다. 그래서 월 예산에서 빠지고 설정마다 한 달에 한 번만 기록된다.
예정일, 확인 대기, 예정 알림 대상, 적용 시작일의 계산은 [고정비 납부 주기 설계](../../docs/features/fixed-cost-cycles/design.md#예정일과-확인-대기)가 소유한다.

스케줄러는 트랜잭션 밖에서 이벤트를 발행한다. `@TransactionalEventListener` 는 기본값으로 트랜잭션 밖 이벤트를 버리므로, 이 리스너는 `fallbackExecution = true` 로 받는다.
알림 목록은 `userUuid` 로 조회하므로 수신자를 구성원마다 정해 저장한다. `userUuid` 가 null 인 알림은 아무에게도 보이지 않는다.

`RECURRING_EXPENSE_SCHEDULER_ENABLED=false` 는 자동 기록만, `RECURRING_EXPENSE_DUE_NOTICE_ENABLED=false` 는 예정 알림만 두 진입점에서 멈춘다. 기본값은 켜짐이다.
납부 예정 알림 종류를 모르는 백엔드는 이 알림을 읽지 못한다. 알림을 멈출 때는 버전을 되돌리지 않고 이 값을 끈다.

## 3-1. 반복 수입 자동 기록

```
사용자: POST /families/{familyUuid}/recurring-incomes
    │  body: { name, amount, categoryUuid, schedule: { kind, dayOfMonth? } }
    ▼
RecurringIncome 저장 (effective_from = 한국 업무 날짜 다음 날)

        ┌────────────────────────────────────────────┐
        │  매일 KST 새벽 1시 + 서버 기동 직후          │
        │  RecurringIncomeScheduler (스위치가 켜졌을 때) │
        └──────────┬─────────────────────────────────┘
                   ▼
        ACTIVE 설정의 (가족, 설정) 후보만 조회
                   ▼  (후보마다 트랜잭션 하나, RecurringIncomeGenerator)
        가족 행 잠금 → 설정 재조회 → 한국 업무 날짜와 이번 달 예정일 계산
        예정일 ≥ effective_from, 예정일 ≤ 오늘, 그달 이력 없음일 때만
                   ▼
        Income(거래일 = 예정일 자정) + recurring_income_runs(처리일 = 오늘)
        + 활성 구성원마다 오늘의 RECURRING_INCOME_CREATED 알림 생성 또는 건수 갱신
                   ▼
        커밋. 실패하면 셋 다 롤백, 로그만 남기고 다음 후보 계속. 같은 달 다음 실행에서 재시도
```

달이 넘어간 누락분은 만들지 않는다. 자동 수입을 지워도 그달 이력이 남아 다시 만들지 않는다.
`RECURRING_INCOME_SCHEDULER_ENABLED=false` 면 두 진입점이 멈춘다. 기본값은 켜짐이다.
반복 수입 알림 종류가 생기기 전의 백엔드는 이 알림을 읽지 못한다. 자동 기록을 멈출 때는 버전을 되돌리지 않고 이 값을 끈다.
기동 직후 실행은 예외를 모두 잡아 로그만 남기므로 앱 기동을 실패시키지 않는다.

## 4. 카테고리 삭제 시 연쇄 처리

```
DELETE /families/{familyUuid}/categories/{categoryUuid}
    │
    ▼
CategoryService.deleteCategory()
    ├─ 기본 카테고리 여부 체크 (is_default=true → 삭제 불가)
    ├─ 종류별 기본 카테고리 조회 (지출: 미분류, 수입: 기타 수입)
    ├─ EXPENSE → 지출 전체 이력과 ACTIVE 반복 지출을 미분류로 이관
    ├─ INCOME → 수입 전체 이력과 반복 수입 설정을 기타 수입으로 이관 (설정은 활성 상태 유지)
    ├─ EXPENSE → 예산 항목에서 이 카테고리를 뺀다 (budget_item_categories 행 삭제)
    └─ Category status → DELETED + 캐시 무효화
```

## 5. 대시보드 조회

```
GET /families/{familyUuid}/dashboard/stats/monthly?year=2026&month=4
    │
    ▼
DashboardService.getMonthlyStats()
    ├─ 해당 월 예산 합계 (「8. 예산 항목과 예산 요약」)
    ├─ 해당 월 총 수입
    ├─ 월 예산 대비 비율
    └─ 가족 멤버 수
```

```
GET /families/{familyUuid}/dashboard/stats/monthly-trend?from=2026-01&to=2026-06
    │
    ▼
DashboardService.getMonthlyTrend()
    ├─ GROUP BY YEAR, MONTH로 N개월 지출 합계 집계
    └─ 평균 계산 (데이터 있는 월 기준)
```

```
GET /families/{familyUuid}/dashboard/stats/category-breakdown?year=2026&month=5&compareWithPrev=true
    │
    ▼
DashboardService.getCategoryBreakdown()
    ├─ 월 범위는 [그 달 1일 00:00, 다음 달 1일 00:00) 반열린 구간 (다음 달 1일 00:00 지출은 다음 달)
    ├─ 카테고리별 금액·비율 계산
    └─ compareWithPrev=true 시 전월 조회 → delta 계산, previousAmount(직전 달 지출 없으면 0) 함께 응답
        └─ deltaPercent 는 전월 0원이면 null. previousAmount 로 「비교 안 함」 과 「이번 달 새로 생김」 을 구분한다
```

```
GET /families/{familyUuid}/dashboard/budget-summary?year=2026&month=10
    │
    ▼
DashboardService.getBudgetSummary()
    ├─ 예산: 그 달 예산 합계와 families.monthly_budget
    ├─ 생활비: 그 달 생활비 합계와 monthly_budget 에서 항목 한도 합을 뺀 값 (0 미만이면 0)
    └─ 항목: 가족의 ACTIVE 예산 항목마다 그 항목 카테고리의 그 달 지출 합계와 monthly_limit (만든 순서)
```

## 6. 인증 갱신

```
Access Token 만료 (15분)
    │
    ▼
POST /auth/refresh  body: { refreshToken }
    │
    ├─ typ=refresh 이고 유효 → 새 Access + Refresh Token 발급
    ├─ typ 이 refresh 가 아님 (access token, typ 없는 옛 토큰) → 401 (A002)
    └─ Refresh Token 만료 (7일) → 401 → 재로그인 필요
```

API 인증 필터(`JwtAuthenticationFilter`)는 `typ=access` 인 토큰만 인증한다. refresh token 이나 `typ` 없는 토큰은 인증하지 않아 보호 경로에서 401 이 된다([ADR-B19](adr/ADR-B19-jwt-token-type-claim.md)).

보호 경로에서 인증이 없거나 JWT 가 유효하지 않으면 `ApiErrorResponse` 형식의 401(A002)을 반환한다. 인증된 사용자의 권한 부족은 403 을 유지한다.

---

## 7. 연동 토큰으로 부르기 (외부 에이전트)

```
[발급] 사용자가 설정 화면에서 발급 (JWT)
    POST /users/me/api-tokens { name }
        └─ fab_ + 무작위 32바이트(base64url) 생성 → SHA-256 해시만 저장
        └─ 응답에 원문을 한 번 싣는다. 다시 조회할 수 없다

[호출] 외부 에이전트(fos-assistant 의 Hermes profile 에서 도는 이 저장소의 `plugin/` 가계부 플러그인) → 가계부 백엔드 (외부 공인 경로)
    Authorization: Bearer fab_...
        │
        ▼
    ApiTokenAuthenticationFilter (JWT 필터보다 먼저)
        ├─ fab_ 로 시작하지 않으면 → 다음 필터(JWT)로 넘긴다
        ├─ 해시로 ACTIVE 토큰을 찾지 못하거나 토큰 주인이 ACTIVE 사용자가 아니면 → 401 (A002)
        ├─ 허용 목록 밖 경로면 → 403 (A005)
        └─ 통과 → principal = 토큰 주인 userUuid, 권한 API_TOKEN
                  last_used_at 이 5분 넘게 지났으면 갱신
        │
        ▼
    기존 Controller → Service
        └─ 가족 권한 검증은 로그인과 같은 경로 (validateAndGetFamily, validateFamilyAccess, @ValidateFamilyAccess)

허용 목록 (ADR-B18)
    GET    /families
    GET    /families/{familyUuid}/categories
    GET    /families/{familyUuid}/budget-items
    GET    /families/{familyUuid}/dashboard/budget-summary
    GET    /families/{familyUuid}/dashboard/budget-total-as-of
    GET    PUT             /families/{familyUuid}/monthly-goals/{month}
    GET                    /families/{familyUuid}/monthly-goals/{month}/progress
    GET    POST            /families/{familyUuid}/expenses
    GET    PUT    DELETE   /families/{familyUuid}/expenses/{expenseUuid}
    GET    POST            /families/{familyUuid}/payment-methods
           POST            /families/{familyUuid}/card-transactions/preview
           POST            /families/{familyUuid}/card-transactions
    GET    POST            /families/{familyUuid}/incomes
    GET    PUT    DELETE   /families/{familyUuid}/incomes/{incomeUuid}
    GET                    /families/{familyUuid}/recurring-expenses
           PUT             /families/{familyUuid}/recurring-expenses/{uuid}
           POST            /families/{familyUuid}/recurring-expenses/{uuid}/confirm
    GET                    /families/{familyUuid}/recurring-incomes
           PUT             /families/{familyUuid}/recurring-incomes/{uuid}
```

반복 설정은 목록 조회와 항목 수정, 반복 지출의 확인만 연다. 등록과 종료, 반복 지출 `/monthly-total` 은 연동 토큰으로 부를 수 없다.
예산은 예산 항목 목록과 월 예산 요약, 시각 당시 예산 합계 조회만 연다. 예산 항목의 등록, 수정, 삭제, 단건 조회와 다른 `/dashboard/**` 경로는 연동 토큰으로 부를 수 없다.
월 목표는 한 달 목표의 조회와 통째 바꾸기(PUT), 목표 대비 진행 조회를 연다([ADR-B30](adr/ADR-B30-monthly-goals.md)).
결제수단은 목록 조회와 추가만 연다. 이름 변경은 지난 지출의 표시를, 삭제는 가족의 선택 목록을 바꾸므로 사용자가 화면에서 한다.
카드 거래 가져오기는 미리보기와 등록을 연다. 규칙은 [설계](../../docs/features/card-transaction-import/design.md)가 갖는다.
지출 응답의 `recurringExpenseUuid` 로 에이전트가 그 지출을 만든 템플릿을 찾는다. 직접 등록한 지출이면 null 이다.

---

## 8. 예산 항목과 예산 요약

결정 근거는 [ADR-B25](adr/ADR-B25-budget-items.md) 와 [ADR-B26](adr/ADR-B26-monthly-budget-is-total.md) 이다.

```mermaid
flowchart TD
    E[그 달의 ACTIVE 지출] --> X{지출의 예산 제외 표시}
    X -- 켜짐 --> N[어디에도 세지 않는다]
    X -- 꺼짐 --> I{카테고리가 예산 항목에 속하나}
    I -- 속한다 --> ITEM[그 항목의 지출 합계]
    I -- 아니다 --> C{예산 제외 카테고리이거나 반복 지출이 만든 지출인가}
    C -- 그렇다 --> F[고정지출. 예산과 생활비에 세지 않는다]
    C -- 아니다 --> L[생활비 합계]
    ITEM --> T[예산 합계]
    L --> T
```

항목 카테고리의 지출 가운데 카테고리가 예산 제외이거나 반복 지출이 만든 것은 항목 합계에는 들어가고 예산 합계에는 들어가지 않는다.

```
POST /families/{familyUuid}/budget-items
    │  body: { name, monthlyLimit, categoryUuids }
    ▼
BudgetItemService.createBudgetItem()
    ├─ 가족 구성원 검증 (@ValidateFamilyAccess)
    ├─ ACTIVE 항목이 이미 10개 → 400 BI003
    ├─ 같은 이름의 ACTIVE 항목 → 409 BI004
    ├─ 카테고리마다 가족 소속과 EXPENSE 종류 검증 → 없으면 404 CT001, 수입 카테고리면 400 CT005
    ├─ 다른 항목에 이미 속한 카테고리 → 409 BI002
    └─ budget_items 와 budget_item_categories 저장
```

- 수정(`PUT`)은 이름과 한도를 바꾸고 카테고리 묶음을 통째로 바꾼다. 검증은 생성과 같고, 자기 항목에 이미 있던 카테고리는 충돌로 보지 않는다.
- 삭제(`DELETE`)는 항목을 `DELETED` 로 바꾸고 `budget_item_categories` 행을 지운다. 그 카테고리의 지출은 다시 생활비에 들어간다.
- 두 사람이 동시에 같은 카테고리를 서로 다른 항목에 넣으면 `uq_budget_item_categories_category` 가 뒤 요청을 막고 409 BI002 로 응답한다.
- 항목이 하나도 없으면 예산 요약의 `items` 는 빈 배열이다. 월 예산이 0 이면 `living.limit` 은 0 이다.

## 9. 할부 기록과 진행 상황

결정 근거는 [ADR-B27](adr/ADR-B27-installments-outside-budget.md) 이다. 할부는 지출을 만들지 않으므로 다른 도메인을 부르지 않고 이벤트도 내지 않는다.

```mermaid
flowchart TD
    R["GET /families/{familyUuid}/installments"] --> A{가족 구성원인가}
    A -- 아니다 --> F403[403]
    A -- 그렇다 --> L[가족의 ACTIVE 할부를 첫 결제 월, id 순으로 읽는다]
    L --> E{할부가 있나}
    E -- 없다 --> EMPTY[빈 배열]
    E -- 있다 --> NOW[업무 날짜 Asia/Seoul 의 이번 달]
    NOW --> C{이번 달과 첫 결제 월, 마지막 결제 월 비교}
    C -- 첫 결제 월 전 --> UP[UPCOMING. 회차 0, 이번 달 0, 남은 금액 = 총 금액]
    C -- 그 사이 --> IP[IN_PROGRESS. 회차는 첫 결제 월부터 센 달 수, 이번 달은 그 회차 금액]
    C -- 마지막 결제 월 뒤 --> DONE[COMPLETED. 회차 = 개월 수, 남은 금액 0]
```

```
POST /families/{familyUuid}/installments
    │  body: { name, totalAmount, installmentMonths, startMonth, memo }
    ▼
InstallmentService.createInstallment()
    ├─ 가족 구성원 검증 (@ValidateFamilyAccess)
    ├─ 본문 검증 실패(빈 이름 포함) → 400 필드 오류
    ├─ 총 금액 < 개월 수, trim 뒤 이름이 50자 초과 → 400 C001
    └─ installments 저장 (user_uuid = 등록한 사람)
```

- 수정(`PUT`)은 다섯 필드를 통째로 바꾼다. 검증은 생성과 같다. 등록자가 아니어도 같은 가족이면 고친다.
- 삭제(`DELETE`)는 `DELETED` 로 바꾼다. 다른 숫자는 바뀌지 않는다.
- 없는 할부, 지운 할부, 다른 가족의 할부를 고치거나 지우면 404 IS001 이다. 다른 가족의 할부인지 드러내지 않는다.
- 두 사람이 같은 할부를 동시에 고치면 나중에 커밋한 쪽이 남는다. 잠금을 두지 않는다.

## 도메인 간 이벤트 흐름 요약

| 이벤트                         | 발행자    | 구독자       | 트리거             |
| ------------------------------ | --------- | ------------ | ------------------ |
| `ExpenseCreatedEvent`          | expense   | notification | 지출 등록, 카드 거래로 만든 새 지출 |
| `ExpenseUpdatedEvent`          | expense   | notification | 지출 수정          |
| `RecurringExpenseCreatedEvent` | recurring | notification | 스케줄러 자동 생성 |

동기 호출 (향후 이벤트 전환 후보):

- `family → category`: 가족 생성 시 기본 카테고리 생성
- `category → expense/recurring/income`: 카테고리 삭제 시 종류별 기본 카테고리로 이동
- `category → budgetitem`: 카테고리 삭제 시 예산 항목에서 그 카테고리를 뺀다
- `cardimport → expense/installment/recurring/paymentmethod`: 카드 거래와 대조할 기록 조회와 새 기록 저장
- `budgetitem → category`: 항목 저장 시 카테고리의 가족 소속과 종류 검증
- `family → user`: 가족 생성 시 기본 가족 설정
