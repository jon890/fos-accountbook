# 고정비 납부 주기와 납부 예정 알림 기술 설계

[스펙](spec.md)의 일정과 기록 방식을 `recurring_expenses` 의 새 칸으로 저장한다. 확인해서 기록한 지출은 자동 기록과 같은 연결 값을 채워 예산과 중복 방지 규칙을 그대로 쓴다.

## 요구사항 연결

| ID | 해결 방법 |
| --- | --- |
| REQ1 | 납부하는 달을 12비트 정수 `pay_months` 로 저장하고 API 는 숫자 배열로 주고받는다. |
| REQ2 | 1~31 과 말일(0)을 저장하고 달마다 실제 날짜를 계산한다. 계산은 [정기 수입 일정](../../../backend/src/main/java/com/bifos/accountbook/recurring/domain/value/RecurringIncomeSchedule.java)과 함께 쓴다. |
| REQ3 | `record_mode` 가 `AUTO` 인 설정만 자동 생성기가 처리한다. |
| REQ4 | 저장된 설정과 기록된 지출로 확인 대기를 계산해 목록 응답에 담고, 전용 확인 API 가 지출을 만든다. |
| REQ5 | 확인한 지출에도 `recurring_expense_uuid` 와 `year_month` 를 채운다. 예산 쿼리와 유일 키 `uq_recurring_month` 는 바꾸지 않는다. |
| REQ6 | 매일 실행이 새 알림 종류 `RECURRING_EXPENSE_DUE` 를 구성원마다 하루 한 행으로 저장한다. |
| REQ7 | 확인 대기의 범위를 예정 달의 다음 달까지로 계산한다. 따로 저장하는 상태는 없다. |
| REQ8 | 적용 시작일이 있는 설정은 예정일이 오늘 이전이어도 같은 달이면 생성한다. |
| REQ9 | 합계 계산이 조회한 달을 받아 그 달에 내는 활성 설정만 더한다. |
| REQ10 | 목록 항목에 일정, 기록 방식, 조회한 달의 예정일과 상태를 더하고 실제 납부일 순서로 정렬한다. |
| REQ11 | 일정이나 기록 방식의 값이 실제로 바뀐 때만 적용 시작일을 다음 날로 바꾼다. |
| REQ12 | 확인 API 도 가족 구성원 검사와 가족 UUID, 설정 UUID 조회를 쓴다. 종료와 카테고리 이동은 기존 경로를 쓴다. |
| REQ13 | 연동 토큰 허용 목록에 확인 경로를 더하고 MCP 도구를 넓힌다. |
| REQ14 | 기존 행의 새 칸은 기본값과 NULL 로 두고, NULL 이면 지금 실행 규칙을 쓴다. |

## 책임과 경계

| 소유자 | 책임 |
| --- | --- |
| `recurring` | 일정 계산, 자동 기록, 확인 대기, 확인해서 기록, 합계를 맡는다. 자동 기록과 확인 기록은 지출을 만드는 코드 하나를 함께 쓴다. [자동 생성기](../../../backend/src/main/java/com/bifos/accountbook/recurring/application/service/RecurringExpenseGenerator.java) |
| `expense` | 지출과 월별 유일 키를 소유한다. 지출 이력의 시각은 지금처럼 `ExpenseHistoryClock.beginWrite` 로 정한다. |
| `notification` | 알림 행을 소유한다. 구성원별 저장과 메시지 갱신은 [정기 수입 알림](../../../backend/src/main/java/com/bifos/accountbook/notification/application/service/RecurringIncomeNotificationService.java)과 같은 방식이다. |
| 웹, MCP | 예정일과 확인 대기를 다시 계산하지 않고 응답의 값을 쓴다. |

## 인터페이스와 데이터

### 마이그레이션

새 Flyway 파일 하나로 칸만 더한다. 버전은 구현할 때 `main` 의 최신 번호 뒤로 정한다. 기존 행을 고치는 `UPDATE` 는 없다.

```sql
ALTER TABLE recurring_expenses
  ADD COLUMN schedule_day       TINYINT     NULL,
  ADD COLUMN pay_months         SMALLINT    NOT NULL DEFAULT 4095,
  ADD COLUMN record_mode        VARCHAR(20) NOT NULL DEFAULT 'AUTO',
  ADD COLUMN effective_from     DATE        NULL,
  ADD COLUMN due_notified_month VARCHAR(7)  NULL,
  ADD COLUMN due_notified_on    DATE        NULL;
```

| 칸 | 뜻 |
| --- | --- |
| `schedule_day` | 0은 말일, 1~31은 납부일. NULL 이면 `day_of_month` 가 납부일이다 |
| `pay_months` | 1월이 1, 2월이 2, 3월이 4인 비트의 합. 4095는 매달이다. 0은 저장하지 않는다 |
| `record_mode` | `AUTO` 자동 기록, `CONFIRM` 확인하고 기록 |
| `effective_from` | 이 날짜 이후의 예정일만 다룬다. 이 기능 전에 만든 행은 NULL 이다 |
| `due_notified_month` | 마지막으로 예정 알림을 보낸 납부 달(`YYYY-MM`) |
| `due_notified_on` | 그 알림을 보낸 날짜 |

**`day_of_month` 에 넣는 값.** 이전 백엔드는 새 칸을 모르고 `day_of_month` 가 오늘인 활성 설정을 매달 기록한다. 되돌렸을 때 연간 항목이 매달 기록되지 않게 다음처럼 저장한다.

- 매달, 자동 기록, 1~28일이면 지금처럼 `day_of_month` 에 날짜를 넣고 `schedule_day` 는 NULL 로 둔다.
- 그 밖의 설정은 `day_of_month` 를 0 으로 두고 실제 날짜를 `schedule_day` 에 넣는다. 0일은 없으므로 이전 백엔드는 이 설정으로 지출을 만들지 않는다.
- 읽을 때는 `day_of_month` 가 0 이 아니면 그 값, 0 이면 `schedule_day` 가 납부일이다.
- 이 규칙은 설정을 저장할 때마다 적용한다. 이름이나 금액만 고치거나 값을 바꾸지 않고 저장해도 같다. 매달 자동 기록하는 1~28일 설정은 결과가 저장된 값과 같아 바뀌지 않는다.

### 예정일과 확인 대기

| 값 | 계산 |
| --- | --- |
| 달 M 의 예정일 | M 이 `pay_months` 에 있으면 납부일(없는 날이면 말일). 없으면 예정일도 없다 |
| 기록됨 | 그 설정의 `recurring_expense_uuid` 와 M 의 `year_month` 를 가진 지출이 있다. 지운 지출도 센다 |
| 자동 기록 대상 | `AUTO`, 이번 달에 기록되지 않음, `effective_from <= 예정일 <= 오늘`. `effective_from` 이 NULL 이면 예정일이 오늘일 때만 |
| 확인 대기 | `CONFIRM`, 기록되지 않음, M 이 지난달, 이번 달, 다음 달 가운데 하나, `effective_from <= 예정일`, `예정일 - 7일 <= 오늘` |
| 예정 알림 대상 | `CONFIRM` 이거나 `pay_months` 가 4095 가 아님, 기록되지 않음, M 이 이번 달이나 다음 달, `effective_from <= 예정일`, `예정일 - 7일 <= 오늘 <= 예정일`, `due_notified_month` 가 M 이 아님 |

오늘은 한국 시간 날짜다([ADR-B21](../../../backend/docs/adr/ADR-B21-business-date-asia-seoul.md)). `CONFIRM` 이거나 매달이 아닌 설정에는 `effective_from` 이 늘 있다.

### API

기본 주소는 `/api/v1/families/{familyUuid}/recurring-expenses` 다.

| 요청 | 바뀌는 내용 |
| --- | --- |
| `POST /` | `lastDay`(기본 false), `payMonths`(기본 1~12), `recordMode`(기본 `AUTO`)를 더한다. `dayOfMonth` 는 1~31 로 넓히고, `lastDay` 가 true 일 때만 생략한다 |
| `PUT /{uuid}` | 같은 필드를 선택으로 받는다. 보내지 않은 값은 유지한다 |
| `GET /?month=` | 항목에 새 필드를, 응답에 `pendingConfirmations` 를 더한다. `totalMonthlyAmount` 는 `month` 의 합계다 |
| `GET /monthly-total?month=` | 선택 인자 `month` 를 더한다. 생략하면 한국 시간 이번 달이다 |
| `POST /{uuid}/confirm` | 새 경로. 본문은 `{ "yearMonth": "2027-01", "amount": 155610, "date": "2027-01-03" }` 이고 `date` 는 선택(기본 예정일)이다. 201 과 지출 응답을 돌려준다 |

- `payMonths` 는 1~12 의 겹치지 않는 값이 하나 이상이어야 한다. 응답은 오름차순이다.
- `lastDay: true` 와 `dayOfMonth` 를 함께 보내면 400 이다. 수정에서 `dayOfMonth` 만 보내면 말일 설정이 풀린다. 말일 설정에 `lastDay: false` 만 보내면 날짜를 알 수 없으므로 400 이다.
- 항목의 새 응답 필드는 `lastDay`, `payMonths`, `recordMode`, `dueDate`, `monthStatus` 다. 등록과 수정 응답도 이번 달 기준으로 같은 필드를 준다. `dueDate` 는 조회한 달의 예정일이고 내지 않는 달이면 `null` 이다.
- 목록은 `day_of_month` 칸이 아니라 실제 납부일로 정렬한다. 말일은 31 로 보고, 같으면 만든 순서다.
- 응답의 `dayOfMonth` 는 말일이면 31 이다. 이전 MCP 도구가 1~31 만 받으므로 저장 값 0 을 내보내지 않는다.
- `pendingConfirmations` 는 `month` 와 관계없이 오늘 기준이다. 항목은 `recurringExpenseUuid`, `name`, `amount`(설정 금액), `categoryUuid`, `category`, `yearMonth`, `dueDate` 이고 예정일 순서다.
- `month` 와 `yearMonth` 의 형식이 틀리면 `INVALID_INPUT_VALUE`(400)다. [정기 수입 컨트롤러](../../../backend/src/main/java/com/bifos/accountbook/recurring/presentation/controller/RecurringIncomeController.java)의 해석을 따른다.
- 확인할 때의 `date` 는 예정한 달의 전달 1일부터 오늘과 예정일 가운데 늦은 날까지다. 벗어나면 `INVALID_EXPENSE_DATE`(400)다.
- 확인 금액은 정기 지출의 금액과 같은 규칙(0 초과, 정수 10자리, 소수 2자리)이다. 설명은 설정 이름, 카테고리는 설정의 카테고리, 작성자는 확인한 사람, 거래 시각은 그 날짜 0시다.

`monthStatus` 는 조회한 달에 대해 위에서부터 처음 맞는 값이다.

| 값 | 조건 | 화면 문구 |
| --- | --- | --- |
| `NOT_DUE` | 예정일이 없다 | 이번 달 납부 없음 |
| `RECORDED` | 기록됨 | 이번 달 반영됨 |
| `NOT_APPLIED` | 예정일이 적용 시작일보다 이르다. `effective_from` 이 NULL 이면 만든 날의 다음 날을 적용 시작일로 본다 | 다음 납부부터 적용 |
| `PENDING` | 확인 대기 | 확인 필요 |
| `SCHEDULED` | 예정일이 오늘이거나 그 뒤다 | 예정 |
| `MISSED` | 그 밖(놓친 자동 기록, 기한이 지난 확인) | 기록 안 됨 |

이번 달이 아닌 달을 조회하면 문구의 "이번 달" 을 그 달로 바꾼다.

| 확인 요청의 상황 | 응답 |
| --- | --- |
| 활성 설정이 없거나 다른 가족의 설정 | 404 `RECURRING_EXPENSE_NOT_FOUND` |
| 이미 기록했거나 기록한 지출을 지운 달 | 409 `RECURRING_EXPENSE_ALREADY_RECORDED`(새 코드 `RE003`) |
| 그 밖에 확인 대기가 아닌 달, 자동 기록 설정 | 400 `RECURRING_EXPENSE_NOT_CONFIRMABLE`(새 코드 `RE004`) |

### 웹

- 정기 지출 입력에 "매달" 과 "달 고르기"(1~12월 여러 개), 납부일과 말일, 기록 방식을 둔다. 말일 선택은 정기 수입의 입력을 함께 쓴다. 달을 하나도 고르지 않으면 저장을 막는다.
- 수정 창은 납부하는 달, 납부일, 기록 방식 가운데 바꾼 것만 보낸다. 창을 연 사이 다른 구성원이 고친 일정을 되돌리거나 확인 대기를 없애지 않기 위해서다. 하나라도 바꾸면 내일부터 적용된다고 안내한다.
- 조회할 달을 고르지 않았으면 세션 시간대가 아니라 한국 시간 이번 달을 조회한다. 백엔드의 상태 판정과 달이 어긋나지 않게 하기 위해서다.
- 정기 등록의 지출 화면 맨 위에 확인 대기를 보인다. "확인하고 기록" 을 누르면 금액과 날짜가 채워진 창이 열린다. 저장하면 `revalidateTransactionPaths()` 로 달력, 내역, 분석, 예산을 새로 읽는다.
- 409 를 받으면 "이미 기록한 항목이에요" 를 보이고 목록을 새로 읽는다. 그 사이 종료했거나 일정이 바뀐 404 와 400(`RE004`)도 이유를 보이고 새로 읽는다.
- 목록의 합계 이름은 조회한 달을 넣어 "6월 고정비" 처럼 적는다. 분석 화면의 "이달 고정비" 는 이번 달 합계를 그대로 쓴다.
- 새 알림 종류를 응답 스키마, 타입, 아이콘에 더하고, 누르면 읽음 처리한 뒤 `/transactions?tab=recurring` 으로 이동한다.

### MCP

- `list_recurring_expenses` 가 새 항목 필드와 `pendingConfirmations` 를 내보낸다. 항목 스키마의 `dayOfMonth` 는 0~31 로 넓혀, 되돌린 백엔드가 0 을 주어도 목록 전체가 실패하지 않게 한다. 새 필드가 없는 응답도 읽는다. 이때 항목의 새 필드는 기본값이 아니라 `null`(모름)로, 확인 대기는 빈 목록으로 내보낸다.
- `update_recurring_expense` 에 `dayOfMonth` 1~31, `lastDay`, `payMonths`, `recordMode` 를 더한다.
- 새 도구 `confirm_recurring_expense` 는 `recurringExpenseUuid`, `yearMonth`, `amount`, 선택 `date`, `confirmed: true` 를 받는다. 위험도와 승인 값은 `create_expense` 와 같게 둔다.
- `SKILL.md` 에 고정비를 냈다는 말이면 확인 대기를 먼저 찾아 이 도구로 기록하라고 적는다. 가족이 먼저 확인한 고정비를 한 번 더 적지 않도록 다음 순서로 판단한다.
  - 지난달, 이번 달, 다음 달을 조회해 예정일이 낸 날과 가장 가까운 달의 `monthStatus` 를 본다. 1월 3일 예정 건을 12월에 먼저 확인했으면 이번 달만 봐서는 기록된 것을 알 수 없기 때문이다.
  - `RECORDED` 면 다른 달의 대기가 있어도 그 기록을 먼저 보여 주고 새로 등록하지 않는다. `recurring_expense_uuid` 는 설정마다 하나라 앞뒤 달의 지출도 같으므로, 확인할 수 있는 날짜 범위의 지출을 모두 읽고 이번 납부가 맞는지 날짜로 확인받는다. 기록을 지운 달이면 다시 확인할 수 없으므로 일반 지출로 적을지 묻는다.
  - 그 밖에 확인 대기가 있으면 확인받아 기록한다. 대기 없이 `SCHEDULED` 면 나중에 기록되거나 확인할 수 있다고 알리고 따로 적을지 묻는다.
- 오류 응답의 `code` 가 `RE003` 이면 이미 기록한 달, `RE004` 면 지금 확인할 수 없는 달이라고 안내한다. 도구의 오류 코드는 `ACCOUNTBOOK_BAD_REQUEST` 그대로다.

## 실패와 일관성

### 매일 실행

1. 한국 시간 새벽 1시와 서버 기동 직후에 활성 설정의 가족 UUID 와 설정 UUID 만 읽는다. `effective_from` 이 NULL 인 설정은 지금처럼 새벽 1시에만 처리한다.
2. 설정마다 새 트랜잭션에서 `lockActiveByUuid` 로 가족을 먼저 잠그고 설정을 다시 읽는다. 잠그기 전에 설정이나 지출을 읽지 않는다. MySQL 의 반복 읽기에서 옛 값을 보게 되기 때문이다.
3. 잠근 뒤 오늘 날짜를 구해 자동 기록 대상인지 판단하고 지출을 만든다. 한 설정의 실패가 나머지를 막지 않는다. 생성 이벤트와 알림은 지금 방식을 유지한다.
4. 자동 기록이 끝나면 가족마다 새 트랜잭션으로 예정 알림을 처리한다. 가족을 잠그고 대상 설정에 `due_notified_month` 와 `due_notified_on` 을 쓴다. 새 대상이 없으면 알림을 건드리지 않고 끝낸다. 있으면 그 가족에서 `due_notified_on` 이 오늘이고 활성이며 아직 기록되지 않은 설정을 모두 모아 구성원별 알림을 만들거나 메시지를 고친다. 표시와 알림은 함께 저장되거나 함께 취소된다.

알림의 `processed_date` 와 `alert_month` 는 보낸 날 기준이다. 제목은 "고정비 납부 예정", 메시지는 "7일 안에 낼 고정비가 있어요: 자동차세(1월 3일), 자동차보험(1월 5일)" 꼴이고 예정일 순서다. 로그에는 이름과 금액을 남기지 않는다.

실행을 끄는 설정은 `recurring-expense.scheduler.enabled` 와 `recurring-expense.due-notice.enabled` 둘이며 기본값은 켜짐이다. 환경 변수 이름은 `RECURRING_EXPENSE_SCHEDULER_ENABLED`, `RECURRING_EXPENSE_DUE_NOTICE_ENABLED` 다. 앞의 값은 자동 기록만, 뒤의 값은 예정 알림만 멈춘다.

### 등록, 수정, 확인

- 등록, 수정, 종료, 확인은 가족을 먼저 잠근다. [정기 수입 서비스](../../../backend/src/main/java/com/bifos/accountbook/recurring/application/service/RecurringIncomeService.java)의 순서를 따른다.
- 등록하면 `effective_from` 은 다음 날이다. 일정이나 방식이 실제로 바뀌면 `effective_from` 을 다음 날로, 알림 표시 두 칸을 NULL 로 바꾼다. 같은 값을 다시 보내면 그대로 둔다.
- 확인은 잠금, 설정 조회, 기록 여부, 확인 대기 여부, 날짜 범위, 카테고리 검사, `beginWrite`, 지출 저장 순서다. 유일 키 충돌도 409 로 바꾼다. 예산에서 빠지는 지출이므로 예산 알림 이벤트는 내지 않는다.
- 카테고리를 지우면 지금처럼 설정이 기본 카테고리로 옮겨지고 확인 대기도 그 카테고리로 보인다.

### 되돌리는 방법

1. 문제가 자동 기록이나 알림에만 있으면 위 설정 값으로 해당 실행을 끈다.
2. 버전을 되돌릴 때는 PR 1 이 들어간 백엔드까지만 되돌린다. PR 3 이 새 종류의 알림을 저장한 뒤에는 그보다 이전 백엔드가 알림 목록을 읽지 못한다.
3. 새 알림이 한 건도 없으면 PR 1 이전으로도 되돌릴 수 있다. 연간, 확인, 29일 이후 설정은 지출을 만들지 않고, 매달 자동 기록하는 1~28일 설정만 동작한다. 그동안 목록에는 납부일이 0일로 보이고 월 합계에 연간 설정의 금액도 들어간다.
   납부일이 0일로 보이는 설정은 되돌린 동안 수정하지 않는다. 이전 웹은 이름이나 금액만 고쳐도 납부일 1~28일을 함께 받아 저장하므로, 그 뒤에는 이전 백엔드가 매달 지출을 만든다. 되돌리기 전에 `day_of_month` 가 0 인 설정의 납부일(`schedule_day`), 납부하는 달, 기록 방식을 적어 두고, 하나라도 있으면 가족에게 알린 뒤 되돌린다. 되돌린 동안 고친 설정은 다시 배포한 뒤 적어 둔 납부일로 고쳐 저장한다. 납부일이 이미 원래 값과 같아도 한 번 저장해야 `day_of_month` 가 0 으로 돌아간다.
4. 칸과 데이터는 지우지 않는다. 다시 배포하면 저장한 일정으로 이어진다. 이미 만든 지출은 고치지 않는다.

## 검증 전략

| 경계 | 확인할 결과 |
| --- | --- |
| 일정 단위 테스트(고정 Clock) | 30일까지 있는 달의 31일, 윤년과 평년의 2월, 말일, 연말에서 다음 해 1월로 넘어가는 알림과 확인 대기, 한국 시간 자정 |
| 자동 기록 통합 테스트 | 기존 행(`effective_from` NULL)은 기동 직후와 지난 날짜에 기록하지 않는다. 새 행은 같은 달만 보충한다. 지운 지출을 되살리지 않는다. `CONFIRM` 은 기록하지 않는다 |
| 목록과 확인 API 테스트 | 상태 표와 오류 표의 모든 경우, 확인 날짜의 양 끝, 납부일 순서, 설정 금액 유지, 예산 합계 제외, 작성자, 다른 가족의 설정 |
| MySQL 테스트 | 같은 달을 동시에 확인하면 지출 하나와 409 하나. 확인과 설정 종료, 자동 기록과 설정 수정이 겹쳐도 잠근 뒤의 값으로 판단한다 |
| 알림 통합 테스트 | 같은 날 다시 실행해도 구성원마다 한 행, 항목이 늘면 메시지 갱신과 읽음 상태 유지, 매달 자동 기록 항목 제외, 이미 기록한 건 제외 |
| 저장 규칙 테스트 | `day_of_month` 가 0 이 되는 조건, 매달로 되돌리면 원래 날짜로 돌아오는지 |
| 웹 단위 테스트 | 입력 검증, 확인 창의 기본값, 409 처리, 목록 문구, 알림 이동 |
| 플러그인 테스트 | 새 필드가 없는 응답, `dayOfMonth` 0, 확인 도구의 입력과 요청 |

확인할 예외:

- REQ4: 예정일이 1월 3일이면 12월 27일에 확인할 수 있고, 12월 날짜로 기록해도 `year_month` 는 1월이다.
- REQ6: 예정일까지 3일 남았을 때 등록하면 다음 날 실행에서 알린다. 예정일이 지났으면 알리지 않는다.
- REQ8: 자동 기록하는 연간 항목도 7일 전에 알리고 예정일에 기록한다.
- REQ11: 확인 항목을 자동 기록으로 바꾸면 이미 지난 예정일은 기록하지 않는다.

## 결정

| ID | 결정 | 답 | 누가 | 근거 |
| --- | --- | --- | --- | --- |
| DECISION13 | 새 일정을 저장할 자리 | 기존 테이블에 칸을 더하고, 이전 버전이 처리하면 안 되는 설정은 `day_of_month` 를 0 으로 둔다. | 코디네이터 대리 2026-12-25 | 별도 테이블은 목록, 합계, 카테고리 이동을 두 벌로 만든다. 0 을 쓰면 되돌려도 그 설정을 고치지 않는 한 틀린 지출이 생기지 않는다. |
| DECISION14 | 확인 대기를 저장할지 | 저장하지 않고 설정과 지출로 계산한다. | 코디네이터 대리 2026-12-25 | 지출을 만드는 순간 대기가 사라지므로 두 상태가 어긋나지 않는다. |
| DECISION15 | 확인 API 의 자리 | 일반 지출 등록에 연결 값을 받지 않고 전용 경로를 둔다. | 코디네이터 대리 2026-12-25 | 일반 등록 요청으로 예산에서 빠지는 지출을 임의로 만들지 못하게 한다. |
| DECISION16 | 알림 중복 방지 | 설정에 보낸 달을 남기고 알림은 하루 한 행으로 묶는다. | 코디네이터 대리 2026-12-25 | 기존 알림 유일 키를 바꾸지 않고, 실행을 놓쳐도 예정일 전까지 한 번은 보낸다. |
| DECISION17 | PR 을 나누는 방식 | 저장과 API, 웹, 알림 보내기, 플러그인으로 나눈다. | 코디네이터 대리 2026-12-25 | 저장소의 기본은 API 변경을 PR 하나로 내는 것이다. 새 필드가 선택이라 중간 상태도 동작하고, 알림을 읽는 백엔드와 웹이 먼저 배포돼야 한다. |

## PR 나눔

| 번호 | 이름 | 맡는 요구사항 | 앞 PR |
| --- | --- | --- | --- |
| 1 | 납부 주기 저장, 자동 기록, 확인 API(백엔드) | REQ1, REQ2, REQ3, REQ4, REQ5, REQ7, REQ8, REQ9, REQ10, REQ11, REQ12, REQ14 | - |
| 2 | 납부 주기 입력과 확인 화면(웹) | REQ1, REQ2, REQ3, REQ4, REQ7, REQ9, REQ10 | 1 |
| 3 | 납부 예정 알림 보내기(백엔드) | REQ6 | 1, 2 |
| 4 | 고정비 MCP 도구(플러그인) | REQ13 | 1 |

PR 1 은 `NotificationType` 에 새 종류를 더하고 읽기만 한다. 연동 토큰의 확인 경로도 PR 1 에서 연다.

### 환급 기능과의 순서

[지출 환급액](../expense-reimbursement/design.md#pr-나눔)의 PR 을 먼저 모두 머지한다. 다음 파일을 함께 고친다.

- 백엔드와 웹의 겹침은 `ErrorCode`, [백엔드 스키마](../../../backend/docs/data-schema.md), `TransactionFormFields.tsx`, `AddTransactionDialog.tsx`, `EditTransactionDialog.tsx`, `transaction-form-readiness.ts`, `TransactionRow.tsx`, [용어집](../../../frontend/docs/glossary.md)이다.
- 플러그인의 겹침은 `plugin/src/client.ts`, `plugin/src/tools.ts`, `connector.json`, `SKILL.md`, [도구 계약](../../../plugin/docs/contracts/mcp-tools.md), 버전, `CHANGELOG.md`, `dist` 다.

확인해서 기록한 지출도 일반 지출이므로 환급액을 적을 수 있다. 확인 API 에는 환급 필드를 두지 않는다.

### PR 마다 고칠 파일

- PR 1: 새 마이그레이션, `RecurringExpense`, 새 일정 값 클래스, `RecurringExpenseService`, `RecurringExpenseScheduler`, `RecurringExpenseGenerator`, 저장소 구현, `RecurringExpenseDto` 와 요청, 응답 클래스, `RecurringExpenseController`, `ErrorCode`, `NotificationType`, `BudgetAlertService` 의 알림 종류 분기, `ApiTokenAccessPolicy`, `application.yml` 과 테스트. `INVALID_DAY_OF_MONTH` 의 안내 문구도 1~31일로 고친다. 문서는 [백엔드 스키마](../../../backend/docs/data-schema.md), [백엔드 흐름](../../../backend/docs/flow.md), [ADR-B12](../../../backend/docs/adr/ADR-B12-recurring-expense-scheduler.md), [반복 지출 설계](../../../backend/docs/features/recurring-expense/design.md#설정), 백엔드 README 의 환경 변수를 고친다.
- PR 2: `types/recurring-expense.ts`, `lib/schemas/recurring-expense.ts`, `lib/schemas/responses/recurring-expense.ts`, `lib/schemas/responses/notification.ts`, `types/actions/notification`, `actions/recurring-expense/index.ts`(확인 액션 추가), `recurring-expense-service.ts`, 위에 적은 입력 파일, `RecurringExpenseItem.tsx`, `RecurringExpenseList.tsx`, 새 확인 창, `NotificationItem.tsx` 와 테스트. 문서는 웹의 [정기 등록](../../../frontend/docs/features/recurring/design.md), [알림](../../../frontend/docs/features/notifications/design.md), [거래 입력](../../../frontend/docs/features/transaction-entry/design.md)과 용어집을 고친다.
- PR 3: `RecurringExpenseScheduler`, 새 예정 알림 서비스, `RecurringExpense` 의 알림 대상 판단, 반복 수입 알림과 함께 쓰는 일별 알림 저장, `application.yml` 과 테스트. 문서는 [ADR-B08](../../../backend/docs/adr/ADR-B08-event-budget-notifications.md)과 백엔드 흐름, 스키마, README 의 환경 변수를 고친다.
- PR 4: `plugin/src/client.ts`, `plugin/src/tools.ts`, `connector.json`, `SKILL.md`, 도구 계약, 버전, `CHANGELOG.md`, `dist` 와 테스트.
