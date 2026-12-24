# fos-accountbook-backend 데이터 구조 (Canonical)

> 이 파일이 DB 스키마·API 스펙의 **canonical 소스**다.
> 프론트엔드는 `fos-accountbook/docs/data-schema.md`에서 TypeScript 타입으로 파생한다.

---

## 공통 규칙

| 규칙           | 내용                                              |
| -------------- | ------------------------------------------------- |
| **PK**         | BIGINT auto-increment (내부용, 외부 노출 금지)    |
| **외부 ID**    | UUID v4 VARCHAR(36) (API 노출)                    |
| **금액**       | DECIMAL(12, 2) / DECIMAL(15, 2) — BigDecimal      |
| **날짜시간**   | DATETIME(3) — LocalDateTime (서버 UTC 기준)       |
| **삭제**       | Soft Delete — `status` Enum (ACTIVE \| DELETED)   |
| **타임스탬프** | JPA Auditing — `createdAt`, `updatedAt` 자동 관리 |

---

## 엔티티 스키마

> 도메인별로 그룹핑. 패키지 구조와 일치한다 (`docs/code-architecture.md` 참고).

### [user] users

```sql
CREATE TABLE users (
    id             BIGINT       PRIMARY KEY AUTO_INCREMENT,
    uuid           VARCHAR(36)  NOT NULL UNIQUE,
    provider       VARCHAR(50)  NOT NULL,           -- google | naver
    provider_id    VARCHAR(255) NOT NULL,
    name           VARCHAR(255),
    email          VARCHAR(255) NOT NULL UNIQUE,
    email_verified DATETIME(3),
    image          VARCHAR(500),
    status         VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',  -- ACTIVE | DELETED
    created_at     DATETIME(3)  NOT NULL,
    updated_at     DATETIME(3)  NOT NULL,
    UNIQUE KEY uq_provider (provider, provider_id),
    INDEX idx_users_email (email),
    INDEX idx_users_uuid (uuid)
);
```

### [user] user_profiles

```sql
CREATE TABLE user_profiles (
    id                  BIGINT      PRIMARY KEY AUTO_INCREMENT,
    user_uuid           VARCHAR(36) NOT NULL UNIQUE,
    timezone            VARCHAR(50) NOT NULL DEFAULT 'Asia/Seoul',
    language            VARCHAR(10) NOT NULL DEFAULT 'ko',
    currency            VARCHAR(10) NOT NULL DEFAULT 'KRW',
    default_family_uuid VARCHAR(36),
    created_at          DATETIME(3) NOT NULL,
    updated_at          DATETIME(3) NOT NULL
);
```

### [family] families

```sql
CREATE TABLE families (
    id              BIGINT          PRIMARY KEY AUTO_INCREMENT,
    uuid            VARCHAR(36)     NOT NULL UNIQUE,
    name            VARCHAR(100)    NOT NULL,
    monthly_budget  DECIMAL(15, 2)  NOT NULL DEFAULT 0,  -- 0 = 미설정
    status          VARCHAR(20)     NOT NULL DEFAULT 'ACTIVE',
    expense_history_cutoff DATETIME(3),                  -- 지출 이력 시각 상한 (ADR-B31). NULL = 아직 없음
    created_at      DATETIME(3)     NOT NULL,
    updated_at      DATETIME(3)     NOT NULL
);
```

- `expense_history_cutoff` 는 지출 쓰기와 시각 당시 합계 조회가 가족 행을 잠근 뒤 확정한 가장 늦은 시각이다. 쓰기는 지금 시각과 이 값의 다음 밀리초 가운데 큰 값을 쓴다. 이 칸을 고쳐도 `updated_at` 은 바꾸지 않는다

### [family] family_members

```sql
CREATE TABLE family_members (
    id          BIGINT      PRIMARY KEY AUTO_INCREMENT,
    uuid        VARCHAR(36) NOT NULL UNIQUE,
    family_uuid VARCHAR(36) NOT NULL,
    user_uuid   VARCHAR(36) NOT NULL,
    role        VARCHAR(20) NOT NULL,    -- OWNER | MEMBER
    status      VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',  -- ACTIVE | LEFT
    joined_at   DATETIME(3) NOT NULL,
    UNIQUE KEY uq_family_user (family_uuid, user_uuid),
    FOREIGN KEY (family_uuid) REFERENCES families(uuid),
    FOREIGN KEY (user_uuid)   REFERENCES users(uuid)
);
```

### [category] categories

```sql
CREATE TABLE categories (
    id                  BIGINT      PRIMARY KEY AUTO_INCREMENT,
    uuid                VARCHAR(36) NOT NULL UNIQUE,
    family_uuid         VARCHAR(36) NOT NULL,
    name                VARCHAR(50) NOT NULL,
    color               VARCHAR(50),                             -- #RRGGBB 또는 oklch(L C H). 기본값 #6366f1 은 엔티티가 채운다
    icon                VARCHAR(50),
    exclude_from_budget BOOLEAN     NOT NULL DEFAULT FALSE,
    type                VARCHAR(20) NOT NULL DEFAULT 'EXPENSE', -- EXPENSE | INCOME (ADR-B23)
    is_default          BOOLEAN     NOT NULL DEFAULT FALSE,       -- TRUE = 삭제 불가. 종류마다 하나
    status              VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at          DATETIME(3) NOT NULL,
    updated_at          DATETIME(3) NOT NULL,
    INDEX idx_categories_family_uuid (family_uuid)
);
```

### [expense] expenses

```sql
CREATE TABLE expenses (
    id                       BIGINT          PRIMARY KEY AUTO_INCREMENT,
    uuid                     VARCHAR(36)     NOT NULL UNIQUE,
    family_uuid              VARCHAR(36)     NOT NULL,
    category_uuid            VARCHAR(36)     NOT NULL,   -- FK 없음 (캐시 활용, ADR-B05)
    user_uuid                VARCHAR(36)     NOT NULL,   -- FK 없음
    amount                   DECIMAL(12, 2)  NOT NULL,
    description              TEXT,
    date                     DATETIME(3)     NOT NULL,
    exclude_from_budget      BOOLEAN         NOT NULL DEFAULT FALSE,
    recurring_expense_uuid   VARCHAR(36),               -- NULL = 수동 등록, 참조만 (FK 없음)
    year_month               VARCHAR(7),                -- YYYY-MM, 자동 생성 중복 방지용
    status                   VARCHAR(20)     NOT NULL DEFAULT 'ACTIVE',
    created_at               DATETIME(3)     NOT NULL,
    updated_at               DATETIME(3)     NOT NULL,
    refund_amount            DECIMAL(12, 2)  NOT NULL DEFAULT 0,  -- 지금까지 환급받은 총액. 0 = 환급 없음
    refunded_on              DATE,                       -- 마지막으로 환급받은 날짜. 환급이 없으면 NULL
    payment_method_uuid      VARCHAR(36),                -- NULL = 결제수단 없음. FK 없음
    FOREIGN KEY (family_uuid) REFERENCES families(uuid),
    UNIQUE KEY uq_recurring_month (recurring_expense_uuid, year_month),  -- NULL 허용 (MySQL NULL != NULL)
    INDEX idx_expense_family_date  (family_uuid, date),
    INDEX idx_expense_category_uuid (category_uuid),
    INDEX idx_expenses_family_updated (family_uuid, updated_at),  -- 시각 당시 합계의 이력 누락 검사 (ADR-B31)
    INDEX idx_expenses_family_payment_date (family_uuid, payment_method_uuid, date)
);
```

- `created_at`, `updated_at` 은 `Clock` 빈에서 받는다. 지출 쓰기는 가족 행을 잠근 뒤 정한 시각 하나를 감사 시각과 고치기 전 값의 `changed_at` 에 함께 쓴다 (ADR-B31)
- `amount` 는 결제 금액이고, 지출 합계는 모두 실부담액 `amount - refund_amount` 를 더한다. 실부담액은 저장하지 않는다. `refund_amount <= amount` 는 DB 제약이 아니라 서비스가 검사한다. 이유와 API 규칙은 [지출 환급액 설계](../../docs/features/expense-reimbursement/design.md#인터페이스와-데이터)가 갖는다
- `payment_method_uuid` 는 삭제한 결제수단도 가리킨다. 합계 쿼리는 이 칸을 보지 않는다. API 규칙은 [결제수단 설계](../../docs/features/payment-method/design.md#지출-api)가 갖는다

### [paymentmethod] payment_methods

가족이 함께 쓰는 결제수단이다. 이름 규칙과 삭제한 이름을 되살리는 규칙은 [결제수단 설계](../../docs/features/payment-method/design.md#저장)가 갖는다.

```sql
CREATE TABLE payment_methods (
    id          BIGINT      PRIMARY KEY AUTO_INCREMENT,
    uuid        VARCHAR(36) NOT NULL,
    family_uuid VARCHAR(36) NOT NULL,                  -- FK 없음
    name        VARCHAR(50) NOT NULL,
    status      VARCHAR(20) NOT NULL DEFAULT 'ACTIVE', -- ACTIVE | DELETED
    created_at  DATETIME(3) NOT NULL,
    updated_at  DATETIME(3) NOT NULL,
    UNIQUE KEY uq_payment_methods_uuid (uuid),
    INDEX idx_payment_methods_family_status (family_uuid, status)
);
```

- 이름에 유일 키가 없다. 같은 이름은 가족 행 잠금으로 막는다

### [expense] expense_revisions, expense_history_guarantees

지출을 고치거나 지우기 직전의 값과 그 기록을 보장하기 시작한 시각이다 ([ADR-B31](adr/ADR-B31-expense-revisions.md)).

```sql
CREATE TABLE expense_revisions (
    id                  BIGINT          PRIMARY KEY AUTO_INCREMENT,
    expense_uuid        VARCHAR(36)     NOT NULL,
    family_uuid         VARCHAR(36)     NOT NULL,
    changed_at          DATETIME(3)     NOT NULL,   -- 바꾼 시각 = 바꾼 뒤 지출의 updated_at
    amount              DECIMAL(15, 2)  NOT NULL,   -- 아래 칸은 모두 바꾸기 전 값
    date                DATETIME(3)     NOT NULL,
    category_uuid       VARCHAR(36)     NOT NULL,
    exclude_from_budget BOOLEAN         NOT NULL,
    status              VARCHAR(20)     NOT NULL,
    refund_amount       DECIMAL(15, 2)  NOT NULL DEFAULT 0,
    INDEX idx_expense_revisions_expense_changed (expense_uuid, changed_at),
    INDEX idx_expense_revisions_family_changed (family_uuid, changed_at)
);

CREATE TABLE expense_history_guarantees (
    id         SMALLINT     PRIMARY KEY,   -- 늘 1 (단일 행)
    started_at DATETIME(3)  NOT NULL
);
```

- 지출 수정, 삭제, 카테고리 삭제의 일괄 이동이 지출마다 한 줄 남긴다. 설명만 고쳐도 남긴다. 만들기와 가족 삭제의 일괄 삭제는 남기지 않는다. 설명 글은 담지 않는다. 줄은 지우지 않는다
- 시각 `at` 당시 지출 값은 만든 시각이 `at` 뒤면 없고, `at` 뒤의 가장 이른 줄(같은 시각이면 작은 `id`)이 있으면 그 값, 없으면 지금 행이다
- `expense_history_guarantees` 에 행이 없거나 `at` 이 `started_at` 보다 이르면 시각 당시 합계는 `tracked: false` 다
- **보장 시작 시각 기록**: 이력을 남기는 버전으로 모든 쓰기 인스턴스를 바꾼 것을 확인한 뒤 한 번 넣는다. 시각은 애플리케이션 `Clock`(JVM 기본 시간대)의 지역 시각이다. DB 의 `NOW()` 는 세션 시간대가 다를 수 있어 쓰지 않는다

  ```sql
  INSERT INTO expense_history_guarantees (id, started_at) VALUES (1, '<전환을 확인한 뒤의 JVM 시간대 시각>');
  ```

- 이력을 남기지 않는 버전으로 되돌리면 `DELETE FROM expense_history_guarantees WHERE id = 1;` 로 보장을 멈추고, 다시 배포한 뒤 새 시각으로 넣는다

### [income] incomes

```sql
CREATE TABLE incomes (
    id            BIGINT          PRIMARY KEY AUTO_INCREMENT,
    uuid          VARCHAR(36)     NOT NULL UNIQUE,
    family_uuid   VARCHAR(36)     NOT NULL,
    category_uuid VARCHAR(36)     NOT NULL,   -- FK 없음 (캐시 활용, ADR-B05)
    user_uuid     VARCHAR(36)     NOT NULL,   -- FK 없음
    amount        DECIMAL(12, 2)  NOT NULL,
    description   TEXT,
    date          DATETIME(3)     NOT NULL,
    status        VARCHAR(20)     NOT NULL DEFAULT 'ACTIVE',
    created_at    DATETIME(3)     NOT NULL,
    updated_at    DATETIME(3)     NOT NULL,
    FOREIGN KEY (family_uuid) REFERENCES families(uuid),
    INDEX idx_income_family_date   (family_uuid, date),
    INDEX idx_income_category_uuid (category_uuid)
);
```

### [invitation] invitations

```sql
CREATE TABLE invitations (
    id                  BIGINT       PRIMARY KEY AUTO_INCREMENT,
    uuid                VARCHAR(36)  NOT NULL UNIQUE,
    family_uuid         VARCHAR(36)  NOT NULL,
    inviter_user_uuid   VARCHAR(36)  NOT NULL,
    token               VARCHAR(255) NOT NULL UNIQUE,  -- UUID 기반 256bit 랜덤
    status              VARCHAR(50)  NOT NULL DEFAULT 'PENDING',  -- PENDING | ACCEPTED
    expires_at          DATETIME(3)  NOT NULL,
    created_at          DATETIME(3)  NOT NULL,
    FOREIGN KEY (family_uuid)       REFERENCES families(uuid),
    FOREIGN KEY (inviter_user_uuid) REFERENCES users(uuid),
    INDEX idx_invitation_token      (token),
    INDEX idx_invitation_family_uuid (family_uuid)
);
```

### [notification] notifications

```sql
CREATE TABLE notifications (
    id                BIGINT       PRIMARY KEY AUTO_INCREMENT,
    notification_uuid VARCHAR(36)  NOT NULL UNIQUE,
    family_uuid       VARCHAR(36)  NOT NULL,
    user_uuid         VARCHAR(36),                    -- 수신자 UUID (레거시 행 호환을 위해 nullable)
    type              VARCHAR(50)  NOT NULL,           -- BUDGET_50_EXCEEDED | BUDGET_80_EXCEEDED | BUDGET_100_EXCEEDED | RECURRING_EXPENSE_CREATED | RECURRING_EXPENSE_DUE | RECURRING_INCOME_CREATED
    title             VARCHAR(200) NOT NULL,
    message           TEXT         NOT NULL,
    reference_uuid    VARCHAR(36),
    reference_type    VARCHAR(50),                    -- EXPENSE | CATEGORY
    year_month        VARCHAR(7)   NOT NULL,           -- YYYY-MM (중복 방지 키)
    processed_date    DATE,                           -- 반복 지출·수입 알림의 실제 처리일. 예산 알림은 NULL
    is_read           BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at        DATETIME(3)  NOT NULL,
    INDEX idx_notif_family_uuid        (family_uuid),
    INDEX idx_notif_family_type_month  (family_uuid, type, year_month),
    INDEX idx_notif_family_user_created (family_uuid, user_uuid, created_at),
    INDEX idx_notif_user_is_read       (user_uuid, is_read),
    UNIQUE KEY uq_notifications_daily  (family_uuid, user_uuid, type, processed_date)
);
```

현재 알림은 ACTIVE 구성원마다 `user_uuid` 를 채워 저장한다.
납부 예정 알림(`RECURRING_EXPENSE_DUE`)은 구성원·보낸 날마다 한 행이고, `processed_date` 와 연월은 납부 달이 아니라 보낸 날 기준이다([ADR-B08](adr/ADR-B08-event-budget-notifications.md)).
반복 수입 알림은 구성원·처리일마다 한 행이고 같은 날 추가 기록은 메시지의 건수만 갱신한다. 읽음 처리와 건수 갱신은 각자 바꾼 칸만 저장한다([ADR-B29](adr/ADR-B29-recurring-income-notification.md)). `user_uuid` 가 NULL 인 레거시 행은 사용자별 알림 목록에 표시하지 않는다.
중복은 애플리케이션에서 `(family_uuid, user_uuid, type, year_month)` 로 판단한다. `idx_notif_family_type_month` 는 조회 인덱스이며 사용자별 중복을 막는 UNIQUE 제약이 아니다.

### [recurring] recurring_expenses

```sql
CREATE TABLE recurring_expenses (
    id            BIGINT         PRIMARY KEY AUTO_INCREMENT,
    uuid          VARCHAR(36)    NOT NULL UNIQUE,
    family_uuid   VARCHAR(36)    NOT NULL,
    category_uuid VARCHAR(36)    NOT NULL,   -- FK 없음 (ADR-B05)
    user_uuid     VARCHAR(36)    NOT NULL,   -- FK 없음, 최초 등록자
    name          VARCHAR(100)   NOT NULL,
    amount        DECIMAL(12, 2) NOT NULL,
    day_of_month  TINYINT        NOT NULL,   -- 매달 자동 기록하는 1~28일. 그 밖의 설정은 0
    status        VARCHAR(20)    NOT NULL DEFAULT 'ACTIVE',  -- ACTIVE | ENDED
    created_at    DATETIME(3)    NOT NULL,
    updated_at    DATETIME(3)    NOT NULL,
    schedule_day       TINYINT     NULL,                   -- day_of_month 가 0 일 때의 납부일 1~31, 말일은 0
    pay_months         SMALLINT    NOT NULL DEFAULT 4095,  -- 1월 1, 2월 2, 3월 4 인 비트의 합
    record_mode        VARCHAR(20) NOT NULL DEFAULT 'AUTO',  -- AUTO | CONFIRM
    effective_from     DATE        NULL,                   -- 이 날짜 이후의 예정일만 다룬다. NULL 은 납부 주기 기능 전의 설정
    due_notified_month VARCHAR(7)  NULL,                   -- 마지막으로 예정 알림을 보낸 납부 달. 일정을 고치면 NULL
    due_notified_on    DATE        NULL,                   -- 그 알림을 보낸 날짜. 일정을 고치면 NULL
    FOREIGN KEY (family_uuid) REFERENCES families(uuid),
    INDEX idx_recurring_family_uuid (family_uuid),
    INDEX idx_recurring_day (day_of_month)
);
```

`day_of_month` 를 직접 읽지 않고 `RecurringExpense.schedule()` 을 쓴다. 이전 백엔드로 되돌려도 연간이나 확인 설정이 매달 기록되지 않게 0 을 둔다([저장 규칙](../../docs/features/fixed-cost-cycles/design.md#마이그레이션)).

### [recurring] recurring_incomes, recurring_income_runs

- `recurring_incomes`는 가족의 설정과 최초 등록자를 보존한다. `day_of_month`의 0은 말일이고 1~31은 지정일이다. `effective_from`은 일정 적용을 시작하는 한국 업무 날짜다. 종료한 설정은 `ENDED`로 남긴다.
- `recurring_income_runs`는 설정·연월별로 한 행만 허용한다. 가족과 실제 처리일을 함께 저장하며 수입 거래와 분리해 보존한다.
- 수입 카테고리를 삭제하면 연결된 수입 거래와 정기 수입 설정을 같은 가족의 기본 수입 카테고리로 옮긴다.

[반복 수입 모델과 처리 이력](adr/ADR-B28-recurring-income-processing.md)

### [apitoken] api_tokens

외부 에이전트가 사용자 대신 가계부를 부를 때 쓰는 연동 토큰이다 ([ADR-B18](adr/ADR-B18-agent-integration-token.md)).

```sql
CREATE TABLE api_tokens (
    id           BIGINT       PRIMARY KEY AUTO_INCREMENT,
    uuid         VARCHAR(36)  NOT NULL UNIQUE,
    user_uuid    VARCHAR(36)  NOT NULL,   -- 토큰 주인. users(uuid) FK
    name         VARCHAR(50)  NOT NULL,   -- 사용자가 붙인 이름 (예: fos-assistant)
    token_hash   VARCHAR(64)  NOT NULL UNIQUE,  -- 원문의 SHA-256 hex. 원문은 저장하지 않는다
    token_prefix VARCHAR(12)  NOT NULL,   -- 목록 표시용 앞부분 (fab_ + 8자)
    status       VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE',  -- ACTIVE | REVOKED
    last_used_at DATETIME(3),             -- 인증에 쓰인 마지막 시각. 5분 단위로 갱신
    revoked_at   DATETIME(3),
    created_at   DATETIME(3)  NOT NULL,
    updated_at   DATETIME(3)  NOT NULL,
    FOREIGN KEY (user_uuid) REFERENCES users(uuid),
    INDEX idx_api_tokens_user_uuid (user_uuid)
);
```

- 만료는 없다. 폐기하면 `status = REVOKED` 가 되고 다시 살릴 수 없다
- 사용자 한 명이 가질 수 있는 ACTIVE 토큰은 5개까지다

### [budgetitem] budget_items

가족이 만든 예산 항목이다 ([ADR-B25](adr/ADR-B25-budget-items.md)).

```sql
CREATE TABLE budget_items (
    id            BIGINT          PRIMARY KEY AUTO_INCREMENT,
    uuid          VARCHAR(36)     NOT NULL UNIQUE,
    family_uuid   VARCHAR(36)     NOT NULL,   -- FK 없음
    name          VARCHAR(30)     NOT NULL,   -- 가족의 ACTIVE 항목 안에서 중복 불가 (서비스가 검사)
    monthly_limit DECIMAL(15, 2)  NOT NULL DEFAULT 0,  -- 0 = 한도 없음
    status        VARCHAR(20)     NOT NULL DEFAULT 'ACTIVE',  -- ACTIVE | DELETED
    created_at    DATETIME(3)     NOT NULL,
    updated_at    DATETIME(3)     NOT NULL,
    INDEX idx_budget_items_family_uuid (family_uuid)
);
```

- 가족당 ACTIVE 항목은 10개까지다
- 두 테이블은 `utf8mb4_unicode_ci` 로 만든다. `category_uuid` 를 `expenses`, `categories` 와 비교하므로 collation 이 같아야 한다
- 목록과 예산 요약은 만든 순서(`id` 오름차순)로 준다

### [budgetitem] budget_item_categories

항목이 세는 지출 카테고리다.

```sql
CREATE TABLE budget_item_categories (
    id               BIGINT      PRIMARY KEY AUTO_INCREMENT,
    budget_item_uuid VARCHAR(36) NOT NULL,   -- FK 없음
    category_uuid    VARCHAR(36) NOT NULL,   -- FK 없음. EXPENSE 카테고리만
    UNIQUE KEY uq_budget_item_categories_category (category_uuid),  -- 카테고리 하나는 항목 하나에만
    INDEX idx_budget_item_categories_item (budget_item_uuid)
);
```

- `status` 가 없다. 항목을 지우거나 카테고리를 지우거나 항목의 카테고리 묶음을 바꾸면 행을 실제로 지운다
- 그래서 이 테이블에 행이 있는 카테고리는 항상 ACTIVE 항목에 속한다. 생활비 합계 쿼리는 항목의 `status` 를 보지 않고 이 테이블만 본다

### [monthlygoal] monthly_goals, monthly_goal_items

가족의 카테고리별 월 목표다 ([ADR-B30](adr/ADR-B30-monthly-goals.md)). 예산(`families.monthly_budget`, `budget_items`)과 따로 저장한다.

```sql
CREATE TABLE monthly_goals (
    id                     BIGINT       PRIMARY KEY AUTO_INCREMENT,
    uuid                   VARCHAR(36)  NOT NULL UNIQUE,
    family_uuid            VARCHAR(36)  NOT NULL,   -- FK families(uuid)
    year_month             VARCHAR(7)   NOT NULL,   -- YYYY-MM
    version                INT          NOT NULL,   -- 저장할 때마다 1 씩 오른다. 행이 없는 달은 0 으로 읽는다
    confirmed_by_user_uuid VARCHAR(36)  NOT NULL,
    confirmed_at           DATETIME(3)  NOT NULL,
    created_at             DATETIME(3)  NOT NULL,
    updated_at             DATETIME(3)  NOT NULL,
    UNIQUE KEY uq_monthly_goals_family_month (family_uuid, year_month)
);

CREATE TABLE monthly_goal_items (
    id                BIGINT          PRIMARY KEY AUTO_INCREMENT,
    uuid              VARCHAR(36)     NOT NULL UNIQUE,
    monthly_goal_uuid VARCHAR(36)     NOT NULL,   -- FK monthly_goals(uuid)
    category_uuid     VARCHAR(36)     NOT NULL,   -- FK 없음. 카테고리를 지워도 남는다
    amount            DECIMAL(15, 2)  NOT NULL,   -- 원 단위 정수, 0 이상
    reason            VARCHAR(200)    NOT NULL,   -- 근거 한 줄
    UNIQUE KEY uq_monthly_goal_items_goal_category (monthly_goal_uuid, category_uuid)
);
```

- 저장은 통째 바꾸기다. 가족 행을 잠근 뒤 버전을 비교하고, 항목을 모두 지우고 새로 넣은 뒤 버전을 올린다
- 저장할 수 있는 달은 한국 시간 이번 달과 다음 달이다. 목표는 다음 달로 복사하지 않는다

### [installment] installments

할부 한 건이다. 지출을 만들지 않고 예산과 집계에 들어가지 않는다 ([ADR-B27](adr/ADR-B27-installments-outside-budget.md)).

```sql
CREATE TABLE installments (
    id                 BIGINT          PRIMARY KEY AUTO_INCREMENT,
    uuid               VARCHAR(36)     NOT NULL,
    family_uuid        VARCHAR(36)     NOT NULL,   -- FK 없음
    user_uuid          VARCHAR(36)     NOT NULL,   -- FK 없음, 등록한 사람
    name               VARCHAR(50)     NOT NULL,
    total_amount       DECIMAL(12, 2)  NOT NULL,   -- 정수 원만 받는다
    installment_months INT             NOT NULL,   -- 2~60
    start_month        VARCHAR(7)      NOT NULL,   -- YYYY-MM, 첫 결제 월
    memo               VARCHAR(200)    NULL,
    status             VARCHAR(20)     NOT NULL DEFAULT 'ACTIVE',  -- ACTIVE | DELETED
    created_at         DATETIME(3)     NOT NULL,
    updated_at         DATETIME(3)     NOT NULL,
    UNIQUE KEY uq_installments_uuid (uuid),
    INDEX idx_installments_family_uuid (family_uuid)
);
```

- 월 납부액, 회차, 남은 금액은 저장하지 않는다. 조회할 때 계산한다
- `start_month` 는 `expenses.year_month` 와 같은 `YYYY-MM` 문자열이다. 문자열 비교가 날짜 순서와 같다

### [cardimport] card_transactions, card_cancellations

카드사 화면에서 가져온 거래와, 사용자가 처리를 마친 취소다 ([ADR-B32](adr/ADR-B32-card-transaction-number.md)). 칸의 뜻과 거래 번호의 형식은 [카드 거래 가져오기 설계](../../docs/features/card-transaction-import/design.md#저장)가 갖는다.

```sql
CREATE TABLE card_transactions (
    id                 BIGINT         PRIMARY KEY AUTO_INCREMENT,
    uuid               VARCHAR(36)    NOT NULL,
    family_uuid        VARCHAR(36)    NOT NULL,
    user_uuid          VARCHAR(36)    NOT NULL,
    transaction_number VARCHAR(100)   NOT NULL,
    card_company       VARCHAR(20)    NOT NULL,
    approval_number    VARCHAR(12)    NULL,
    card_ref           CHAR(4)        NULL,
    transaction_date   DATE           NOT NULL,
    transaction_time   TIME           NULL,
    amount             DECIMAL(12, 2) NOT NULL,
    foreign_currency   CHAR(3)        NULL,
    foreign_amount     DECIMAL(15, 3) NULL,
    merchant           VARCHAR(200)   NOT NULL,
    record_type        VARCHAR(20)    NOT NULL,
    record_uuid        VARCHAR(36)    NOT NULL,
    created_record     BOOLEAN        NOT NULL,
    other_reading      BOOLEAN        NOT NULL,
    created_at         DATETIME(3)    NOT NULL,
    UNIQUE KEY uq_card_transactions_uuid (uuid),
    UNIQUE KEY uq_card_transactions_family_number (family_uuid, transaction_number),
    INDEX idx_card_transactions_family_date (family_uuid, transaction_date),
    INDEX idx_card_transactions_record (record_type, record_uuid)
);

CREATE TABLE card_cancellations (
    id                 BIGINT         PRIMARY KEY AUTO_INCREMENT,
    uuid               VARCHAR(36)    NOT NULL,
    family_uuid        VARCHAR(36)    NOT NULL,
    user_uuid          VARCHAR(36)    NOT NULL,
    transaction_number VARCHAR(100)   NOT NULL,
    card_company       VARCHAR(20)    NOT NULL,
    approval_number    VARCHAR(12)    NULL,
    card_ref           CHAR(4)        NULL,
    cancellation_date  DATE           NOT NULL,
    cancellation_time  TIME           NULL,
    amount             DECIMAL(12, 2) NOT NULL,
    foreign_currency   CHAR(3)        NULL,
    foreign_amount     DECIMAL(15, 3) NULL,
    merchant           VARCHAR(200)   NOT NULL,
    record_type        VARCHAR(20)    NULL,
    record_uuid        VARCHAR(36)    NULL,
    closed_at          DATETIME(3)    NOT NULL,
    created_at         DATETIME(3)    NOT NULL,
    UNIQUE KEY uq_card_cancellations_uuid (uuid),
    UNIQUE KEY uq_card_cancellations_family_number (family_uuid, transaction_number),
    INDEX idx_card_cancellations_family_date (family_uuid, cancellation_date)
);
```

- `record_type` 은 `EXPENSE` 나 `INSTALLMENT`, `record_uuid` 는 그 지출이나 할부의 UUID 다. FK 는 없고 기록을 지워도 행은 남는다
- 이미 있는 지출을 읽은 거래도 한 행을 더할 뿐 지출은 고치지 않는다. 합계 쿼리는 두 테이블을 보지 않는다

---

## 마이그레이션 이력 (Flyway)

| 버전 | 설명                                                                            |
| ---- | ------------------------------------------------------------------------------- |
| V1   | 초기 스키마: users, families, family_members, categories, expenses, invitations |
| V2   | incomes 테이블 추가                                                             |
| V3   | users에 default_family_uuid 추가 (이후 V5에서 user_profiles로 이관)             |
| V4   | user_profiles 테이블 생성                                                       |
| V5   | user_profiles에 default_family_uuid 이관                                        |
| V6   | users에 status 컬럼 추가                                                        |
| V7   | deleted_at → status Enum으로 전환 (Soft Delete 통일)                            |
| V8   | families에 monthly_budget 추가                                                  |
| V9   | notifications 테이블 생성                                                       |
| V10  | notifications 인덱스 추가                                                       |
| V11  | expenses/categories에 exclude_from_budget 추가                                  |
| V12  | categories에 is_default 추가                                                    |
| V13  | expenses에 recurring_expense_uuid, year_month 추가 + UNIQUE constraint          |
| V14  | recurring_expenses 테이블 생성                                                  |
| V20260930_1400 | api_tokens 테이블 생성 (이후 타임스탬프 버전, backend CLAUDE.md 「Database」) |
| V20261001_1200 | categories 에 type 추가, 기존 카테고리 분류, 수입 기본 카테고리 생성 ([ADR-B23](adr/ADR-B23-category-type.md)) |
| V20261002_1200 | budget_items, budget_item_categories 테이블 생성 ([ADR-B25](adr/ADR-B25-budget-items.md)) |
| V20261004_1200 | installments 테이블 생성 ([ADR-B27](adr/ADR-B27-installments-outside-budget.md)) |
| V20261130_1200 | recurring_incomes, recurring_income_runs 테이블 생성 |
| V20261201_1200 | notifications 에 processed_date 와 일별 유일 키 추가 ([ADR-B29](adr/ADR-B29-recurring-income-notification.md)) |
| V20261202_1200 | families 에 expense_history_cutoff, expense_revisions·expense_history_guarantees 테이블, expenses 의 (family_uuid, updated_at) 색인 추가 ([ADR-B31](adr/ADR-B31-expense-revisions.md)) |
| V20261202_1300 | monthly_goals, monthly_goal_items 테이블 생성 ([ADR-B30](adr/ADR-B30-monthly-goals.md)) |
| V20261225_1200 | expenses 에 refund_amount·refunded_on, expense_revisions 에 refund_amount 추가 ([지출 환급액 설계](../../docs/features/expense-reimbursement/design.md#마이그레이션)) |
| V20261225_1400 | payment_methods 테이블 생성, expenses 에 payment_method_uuid 와 (family_uuid, payment_method_uuid, date) 색인 추가 ([결제수단 설계](../../docs/features/payment-method/design.md#저장)) |
| V20261225_1500 | recurring_expenses 에 납부하는 달, 납부일, 기록 방식, 적용 시작일, 예정 알림 표시 추가 ([고정비 납부 주기 설계](../../docs/features/fixed-cost-cycles/design.md#마이그레이션)) |
| V20261225_1600 | card_transactions, card_cancellations 테이블 생성 ([ADR-B32](adr/ADR-B32-card-transaction-number.md)) |

---

## API 엔드포인트 전체 목록

> 도메인별로 그룹핑. `Base: /api/v1`

```
# [user] 인증
POST   /auth/social-login          소셜 로그인 (프론트엔드 서버 서명 필요, ADR-B17)
POST   /auth/refresh               토큰 갱신 (공개)

# [user] 사용자 프로필
GET    /users/me/profile            프로필 조회
PUT    /users/me/profile            프로필 수정

# [apitoken] 연동 토큰 (JWT 로만 부른다. 연동 토큰으로는 부를 수 없다)
POST   /users/me/api-tokens            발급. 응답에만 토큰 원문이 한 번 실린다
GET    /users/me/api-tokens            내 ACTIVE 토큰 목록
DELETE /users/me/api-tokens/{uuid}     폐기

# [family] 가족
POST   /families                   가족 생성
GET    /families                   내 가족 목록
GET    /families/{uuid}            가족 상세
GET    /families/{uuid}/members    구성원 목록 (가입 순서)
PUT    /families/{uuid}            가족 수정 (OWNER)
DELETE /families/{uuid}            가족 삭제 (OWNER)

# [category] 카테고리
POST   /families/{uuid}/categories            카테고리 생성
GET    /families/{uuid}/categories            목록
GET    /families/{uuid}/categories/{uuid}     상세
PUT    /families/{uuid}/categories/{uuid}     수정
DELETE /families/{uuid}/categories/{uuid}     삭제 (기본 카테고리 불가)

# [budgetitem] 예산 항목 (ADR-B25)
POST   /families/{uuid}/budget-items          항목 생성
GET    /families/{uuid}/budget-items          ACTIVE 항목 목록 (만든 순서)
PUT    /families/{uuid}/budget-items/{uuid}   수정 (카테고리 묶음은 통째로 바꾼다)
DELETE /families/{uuid}/budget-items/{uuid}   삭제 (Soft Delete)

# [installment] 할부 (ADR-B27)
POST   /families/{uuid}/installments          등록
GET    /families/{uuid}/installments          ACTIVE 할부 목록 (첫 결제 월, id 순). 진행 상황을 계산해 담는다
PUT    /families/{uuid}/installments/{uuid}   수정 (다섯 필드를 통째로 바꾼다)
DELETE /families/{uuid}/installments/{uuid}   삭제 (Soft Delete)

# [paymentmethod] 결제수단 (요청과 응답: docs/features/payment-method/design.md)
GET    /families/{uuid}/payment-methods          ACTIVE 결제수단 목록 (이름순)
POST   /families/{uuid}/payment-methods          추가 (같은 이름이 있으면 그것을 200 으로 준다)
PUT    /families/{uuid}/payment-methods/{uuid}   이름 변경
DELETE /families/{uuid}/payment-methods/{uuid}   삭제 (Soft Delete)

# [cardimport] 카드 거래 가져오기 (요청과 응답: docs/features/card-transaction-import/design.md)
POST   /families/{uuid}/card-transactions/preview   대조 결과만 준다. 저장하지 않는다
POST   /families/{uuid}/card-transactions           대조해 등록 (같은 요청을 다시 보내도 한 번만 저장한다)

# [expense] 지출
POST   /families/{uuid}/expenses              등록
GET    /families/{uuid}/expenses              목록 (페이징, 필터)
GET    /families/{uuid}/expenses/{uuid}       상세
PUT    /families/{uuid}/expenses/{uuid}       수정
DELETE /families/{uuid}/expenses/{uuid}       삭제 (Soft Delete)

# [income] 수입
POST   /families/{uuid}/incomes               등록
GET    /families/{uuid}/incomes               목록 (페이징, 필터)
GET    /families/{uuid}/incomes/{uuid}        상세
PUT    /families/{uuid}/incomes/{uuid}        수정
DELETE /families/{uuid}/incomes/{uuid}        삭제 (Soft Delete)

# [recurring] 반복 지출
POST   /families/{uuid}/recurring-expenses                    설정 등록 (납부일이나 말일, 납부하는 달, 기록 방식. 다음 날부터 적용)
GET    /families/{uuid}/recurring-expenses                    목록 (month=YYYY-MM, 기본 한국 시간 이번 달. 그 달의 상태와 합계, 오늘 기준 pendingConfirmations 포함)
GET    /families/{uuid}/recurring-expenses/monthly-total      그 달에 내는 설정의 합계 (month=YYYY-MM, 기본 한국 시간 이번 달)
PUT    /families/{uuid}/recurring-expenses/{uuid}             보낸 필드만 수정 (일정과 기록 방식은 다음 날부터, ADR-B13)
POST   /families/{uuid}/recurring-expenses/{uuid}/confirm     확인 대기를 고정지출로 기록 (yearMonth, amount, 선택 date)
DELETE /families/{uuid}/recurring-expenses/{uuid}             종료 (ENDED, Soft Delete)

# [recurring] 반복 수입
POST   /families/{uuid}/recurring-incomes                     설정 등록 (schedule: DAY_OF_MONTH 1~31 또는 LAST_DAY, 다음 날부터 적용)
GET    /families/{uuid}/recurring-incomes                     활성 목록 (month=YYYY-MM, 기본 한국 시간 이번 달, processedForMonth 포함)
PUT    /families/{uuid}/recurring-incomes/{uuid}              보낸 필드만 수정 (일정이 바뀔 때만 적용 시작일 갱신)
DELETE /families/{uuid}/recurring-incomes/{uuid}              종료 (ENDED, 기록된 수입 유지)

# [invitation] 초대
POST   /invitations/families/{uuid}           초대장 생성 (OWNER)
GET    /invitations/families/{uuid}           초대장 목록 (OWNER)
GET    /invitations/token/{token}             초대장 조회 (공개)
POST   /invitations/accept                    초대 수락
DELETE /invitations/{uuid}                    초대장 삭제

# [notification] 알림
GET    /families/{uuid}/notifications                         알림 목록
GET    /families/{uuid}/notifications/unread-count            읽지 않은 수
PATCH  /families/{uuid}/notifications/{uuid}/read             읽음 처리
POST   /families/{uuid}/notifications/mark-all-read           전체 읽음

# [dashboard] 대시보드
GET    /families/{uuid}/dashboard/stats/monthly               월별 통계
GET    /families/{uuid}/dashboard/daily-stats                 일별 통계
GET    /families/{uuid}/dashboard/expenses/by-category        카테고리별 지출
GET    /families/{uuid}/dashboard/stats/monthly-trend         월별 지출 추이 (from/to)
GET    /families/{uuid}/dashboard/stats/category-breakdown    카테고리 분포 + 전월 delta
GET    /families/{uuid}/dashboard/budget-summary              생활비와 예산 항목별 쓴 금액과 한도 (year, month 필수)
GET    /families/{uuid}/dashboard/budget-total-as-of          시각 당시 예산 대상 지출 합계 (month=YYYY-MM, at=오프셋 ISO 8601, 둘 다 선택. ADR-B31)

# [monthlygoal] 월 목표 (ADR-B30)
GET    /families/{uuid}/monthly-goals/{YYYY-MM}               한 달 목표 (저장 전이면 version 0, 빈 items)
PUT    /families/{uuid}/monthly-goals/{YYYY-MM}               통째로 바꾸기 (expectedVersion, items). 409 MG001 이면 data 에 지금 목표
GET    /families/{uuid}/monthly-goals/{YYYY-MM}/progress      카테고리별 목표, 쓴 금액, 남은·넘은 금액, 비율, 80%·100% 초과
```

시각 당시 합계, 월 목표, 진행의 요청과 응답 칸은 [월말 지출 리뷰 기술 설계](../../docs/features/spending-review/design.md#인터페이스와-데이터)가 소유한다.

### 예산 항목 요청과 응답

생성과 수정의 요청 본문은 같다.

| 필드 | 타입 | 규칙 |
|---|---|---|
| `name` | 문자열 | 필수. 앞뒤 공백을 뺀 1~30자. 가족의 ACTIVE 항목 안에서 중복 불가 |
| `monthlyLimit` | 숫자 | 필수. 0 이상 정수, 13자리까지. 0 은 한도 없음 |
| `categoryUuids` | 문자열 배열 | 필수. 1개 이상. 중복 없이. 그 가족의 ACTIVE `EXPENSE` 카테고리만 |

응답 `BudgetItemResponse` 는 `uuid`, `name`, `monthlyLimit`, `categoryUuids`, `createdAt`, `updatedAt` 을 담는다.
생성은 201, 수정과 삭제는 200 이다. 삭제의 `data` 는 null 이다.

| 에러 코드 | HTTP | 뜻 |
|---|---|---|
| `BI001` `BUDGET_ITEM_NOT_FOUND` | 404 | 항목이 없거나 다른 가족의 항목이다 |
| `BI002` `BUDGET_ITEM_CATEGORY_CONFLICT` | 409 | 카테고리가 이미 다른 항목에 속한다 |
| `BI003` `BUDGET_ITEM_LIMIT_EXCEEDED` | 400 | 가족의 ACTIVE 항목이 이미 10개다 |
| `BI004` `BUDGET_ITEM_ALREADY_EXISTS` | 409 | 같은 이름의 ACTIVE 항목이 있다 |
| `CT001`, `CT005` | 404, 400 | 카테고리가 없다, 수입 카테고리다 |
| `C001` | 400 | 본문 검증 실패 |

### 할부 요청과 응답

생성과 수정의 요청 본문은 같다.

| 필드 | 타입 | 규칙 |
|---|---|---|
| `name` | 문자열 | 필수. 앞뒤 공백을 뺀 1~50자 |
| `totalAmount` | 숫자 | 필수. 1 이상 정수, 10자리까지. `installmentMonths` 이상이어야 한다 |
| `installmentMonths` | 정수 | 필수. 2~60 |
| `startMonth` | 문자열 | 필수. `YYYY-MM` |
| `memo` | 문자열 | 선택. 200자까지. 앞뒤 공백을 뺀 값이 비면 null 로 저장한다 |

응답 `InstallmentResponse` 다. 계산 필드는 업무 날짜(Asia/Seoul)의 이번 달 기준이다.

| 필드 | 뜻 |
|---|---|
| `uuid`, `userUuid`, `name`, `totalAmount`, `installmentMonths`, `startMonth`, `memo`, `createdAt`, `updatedAt` | 저장한 값. `userUuid` 는 등록한 사람 |
| `endMonth` | 마지막 결제 월. `startMonth` 에서 `installmentMonths - 1` 달 뒤 |
| `monthlyAmount` | 2회차부터의 월 납부액. 총 금액 ÷ 개월 수를 원 단위로 내림 |
| `firstMonthAmount` | 1회차 납부액. 총 금액 - 월 납부액 × (개월 수 - 1) |
| `currentRound` | 이번 달까지 낸 회차 수. 0 ~ `installmentMonths` |
| `thisMonthAmount` | 이번 달에 내는 금액. 결제 기간 밖이면 0 |
| `remainingAmount` | 이번 달 회차까지 낸 뒤 남은 금액 |
| `progress` | `UPCOMING`(첫 결제 월 전), `IN_PROGRESS`, `COMPLETED`(마지막 결제 월 뒤) |

생성은 201, 수정과 삭제는 200 이다. 삭제의 `data` 는 null 이다.

| 에러 코드 | HTTP | 뜻 |
|---|---|---|
| `IS001` `INSTALLMENT_NOT_FOUND` | 404 | 할부가 없거나 지웠거나 다른 가족의 할부다 |
| `C001` | 400 | 총 금액이 개월 수보다 작음, trim 뒤 이름이 50자 초과 |
| 필드 오류 `VALIDATION_ERROR` | 400 | 본문 검증 실패(빈 이름 포함). 최상위 `code` 없이 필드 오류 목록으로 온다 |

### 예산 요약과 생활비 합계

`budget-summary` 의 응답 `BudgetSummaryResponse` 다.

| 필드 | 타입 | 뜻 |
|---|---|---|
| `year`, `month` | 숫자 | 요청한 연월 |
| `total.spent` | 숫자 | 그 달 예산 합계 |
| `total.limit` | 숫자 | `families.monthly_budget`(전체 예산). 0 = 미설정 |
| `living.spent` | 숫자 | 그 달 생활비 합계 |
| `living.limit` | 숫자 | `total.limit` 에서 ACTIVE 항목 `limit` 의 합을 뺀 값. 0 보다 작으면 0 |
| `allocationExceeded` | 불리언 | `total.limit` 이 0 보다 크고 항목 `limit` 의 합이 그보다 크면 true |
| `items[]` | `{ budgetItemUuid, name, limit, spent }` | ACTIVE 항목. 만든 순서. `limit` 0 = 한도 없음 |

합계 규칙은 [ADR-B25](adr/ADR-B25-budget-items.md) 와 [ADR-B26](adr/ADR-B26-monthly-budget-is-total.md) 이 정한다.
지출마다 더하는 값은 결제 금액에서 환급액을 뺀 실부담액이다.
고정지출은 지출의 예산 제외 표시가 있거나, 카테고리가 예산 제외이거나, `recurring_expense_uuid` 가 있는 지출이다.

| 합계 | 더하는 지출 |
|---|---|
| 예산 | 그 달 ACTIVE 지출 가운데 고정지출이 아닌 것. 항목 카테고리의 지출도 포함한다 |
| 생활비 | 예산 합계의 지출 가운데 카테고리가 `budget_item_categories` 에 없는 것 |
| 항목 | 그 달 ACTIVE 지출 가운데 카테고리가 그 항목에 속하고 지출의 예산 제외 표시가 없는 것. 카테고리의 예산 제외 표시와 반복 지출 여부는 보지 않는다 |

`stats/monthly` 의 `monthlyExpense` 와 예산 알림의 기준 금액은 예산 합계다. `remainingBudget` 은 `budget - monthlyExpense` 다.
지난달을 조회해도 지금의 항목 구성으로 계산한다.

### 응답에 담는 등록자

지출과 수입의 응답(`ExpenseResponse`, `IncomeResponse`)은 등록한 사용자의 `userUuid` 를 담는다.
이름과 사진은 담지 않는다. 화면은 `GET /families/{uuid}/members` 로 받은 구성원 목록에서 `userUuid` 로 찾는다.
가족을 떠난 구성원의 기록도 `userUuid` 는 남으므로, 화면은 목록에서 찾지 못한 경우를 따로 표시한다.

구성원 목록 응답의 `data`는 `userUuid`, `name`, `email`, `image`, `role`, `joinedAt`을 담은 배열이다.
`name`과 `image`는 null일 수 있고, `email`은 사용자에게 있으면 담는다.
`ACTIVE` 구성원만 가입 시각 오름차순으로 반환하며 가족 구성원만 조회할 수 있다.

`daily-stats` 는 날짜별 합계와 함께 날짜마다 등록자별 지출을 준다.

| 필드 | 타입 | 뜻 |
|---|---|---|
| `dailyStats[].date` | `YYYY-MM-DD` | 거래가 있는 날만. 날짜 오름차순 |
| `dailyStats[].income`, `dailyStats[].expense` | 숫자 | 그날 가족 전체 합계 |
| `dailyStats[].memberExpenses[]` | `{ userUuid, amount }` | 그날 지출이 있는 등록자만. `userUuid` 오름차순 |
| `totalIncome`, `totalExpense` | 숫자 | 그 달 가족 전체 합계 |

합계는 삭제되지 않은(`ACTIVE`) 지출과 수입을 모두 더한다. 지출은 실부담액을 더한다. 예산 제외 표시는 보지 않는다.
그 달 등록자별 누적 합계와 등록자별 수입 합계는 담지 않는다. 홈은 누적 금액 대신 예산 카드를 보여 준다. 달력은 등록자별로 지출만 비교하고, 수입은 날짜를 눌러 목록에서 본다.
