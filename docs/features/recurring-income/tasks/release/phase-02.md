# Phase 02. 자동 기록 스케줄러와 당일 앱 알림

**Execution profile**: deep

## 목표

한국 시간 기준으로 이번 달 예정일이 지난 미처리 설정을 설정별 트랜잭션에서 수입으로 기록하고, 같은 트랜잭션에서 처리 이력과 당일 알림 건수를 저장한다.

**범위 외**: 설정 API(phase 01), 웹 표시(phase 03~05), MCP.

## 컨텍스트

- 기존 반복 지출 경로 `RecurringExpenseScheduler`·`RecurringExpenseGenerator`·`RecurringExpenseEventListener`는 바꾸지 않는다. 수입은 이벤트 대신 생성 트랜잭션 안에서 알림을 쓴다(ADR-B29).
- 가족 잠금은 1단계가 넣은 `FamilyRepository.lockActiveByUuid`를 쓴다. 설정 변경·카테고리 삭제·가족 삭제도 같은 잠금을 먼저 잡는다.
- 수입 저장은 `income` 모듈이 소유한다. 생성기는 `IncomeService`의 내부 경로만 부른다.
- 알림 읽음 처리 `NotificationService.markAsRead`는 엔티티 변경 감지로 저장한다. Hibernate 기본은 모든 칸을 UPDATE하므로 메시지 갱신과 동시에 돌면 서로 덮는다.
- 테스트 설정은 `backend/src/test/resources/application-test.yml`이다.

**요구사항**: REQ1, REQ2, REQ4, REQ5, REQ7, REQ8, REQ9, REQ11, REQ12

**근거 문서**: `docs/features/recurring-income/spec.md`, `docs/features/recurring-income/design.md`, `backend/docs/adr/ADR-B28-recurring-income-processing.md`, `backend/docs/adr/ADR-B29-recurring-income-notification.md`, `backend/docs/adr/ADR-B21-business-date-asia-seoul.md`

## 의도 메모

- 후보는 활성 설정의 `(familyUuid, uuid)` 쌍만 모은다. 생성 트랜잭션의 첫 문장은 가족 잠금이고, 잠금 전에는 설정을 읽지 않는다. 잠금 전에 읽으면 영속성 컨텍스트와 MySQL REPEATABLE READ 스냅샷에 옛 값이 남아 직전 수정·종료를 놓친다.
- 유일 키 충돌을 포함한 저장 실패는 생성 트랜잭션 밖(스케줄러)에서 잡아 로그만 남기고 다음 설정으로 간다. 로그에는 설정 UUID·연월과 예외 종류만 쓰고 이름과 금액은 쓰지 않는다.
- 자동 기록 스위치 `recurring-income.scheduler.enabled`는 새벽 실행과 기동 실행을 함께 끈다. 되돌릴 때 새 백엔드에서 이 값만 끄면 된다. 기본값은 켜짐(`true`)이다(사용자 결정 2026-11-30: 백엔드와 웹이 같은 머지로 함께 배포되고 이전 웹은 새 알림을 건너뛰므로 켠 채 배포한다). 스위치는 빈 생성 조건이 아니라 `@Value`로 읽어 새벽·기동 진입점에서만 확인한다. 테스트 설정은 `false`이고, 테스트는 스위치를 보지 않는 `runOnce()`를 직접 부른다.
- 기존 반복 지출의 1~28일 범위, 월별 유일 키, 고정지출 합계는 그대로다.

## 작업 항목

### 1. 일정 계산과 단위 테스트

`RecurringIncomeSchedule.dateIn(YearMonth)`를 더한다. 말일과 짧은 달은 `YearMonth.lengthOfMonth()`로 보정한다. `RecurringIncomeScheduleTest`(신규, 단위)에서 31일의 4월 30일, 말일의 2028년 2월 29일·2027년 2월 28일, 25일이 주말이어도 25일, 31일 설정이 5월에 다시 31일, 12월 말일을 확인한다.

### 2. 수입 내부 생성 경로와 알림 저장

- `IncomeService.createRecurringIncome(Family family, CustomUuid categoryUuid, CustomUuid userUuid, BigDecimal amount, String description, LocalDateTime date)`를 `Propagation.MANDATORY`로 더한다. 권한 검사는 하지 않고 일반 `Income`을 저장한다.
- `NotificationType.RECURRING_INCOME_CREATED("RECURRING_INCOME_CREATED", "반복 수입 자동 기록", ...)`를 더한다.
- `Notification`에 `processedDate`(`processed_date DATE NULL`)와 유일 키 `uq_notifications_daily (family_uuid, user_uuid, type, processed_date)`, `@DynamicUpdate`를 더한다. 읽음 처리는 `is_read`만 갱신하게 된다.
- `notification/application/service/RecurringIncomeNotificationService.java`(신규): `recordDailyCount(CustomUuid familyUuid, LocalDate processedDate, long count)`를 `Propagation.MANDATORY`로 둔다. 활성 구성원마다 `(가족, 구성원, 종류, 처리일)` 행이 있으면 메시지만 JPQL UPDATE하고, 없으면 `alert_month=처리일 연월`로 새로 만든다. 메시지는 「오늘 반복 수입 N건이 자동으로 기록되었습니다.」 처럼 건수만 담는다.
- `NotificationRepository`·구현·JPA 저장소에 `findDaily(...)`, `updateMessage(id, message)`를 더한다. 마이그레이션 `V20261201_1200__add_notification_processed_date.sql`이 칸과 유일 키를 더한다. 기존 행은 NULL로 남는다.

### 3. 생성기와 스케줄러

- `recurring/application/service/RecurringIncomeGenerator.java`(신규, `@Transactional`): `generate(CustomUuid familyUuid, CustomUuid uuid)`가 가족 잠금(`lockActiveByUuid`, 첫 문장) → 활성 설정 조회(`findActiveByFamilyUuidAndUuid`) → 잠금 뒤 한국 업무 날짜 `today`와 `YearMonth.from(today)` → 예정일 `dateIn` → `effectiveFrom <= 예정일 <= today`이고 그 달 이력이 없을 때만 카테고리를 `validateActiveCategory(..., INCOME)`로 확인하고 수입(거래일 예정일 자정, 설명은 설정 이름, 작성자는 설정 작성자)·이력(`processedDate=today`)을 저장한 뒤 `countByFamilyUuidAndProcessedDate`로 당일 건수를 세어 알림을 갱신한다. 기록했는지를 boolean으로 돌려준다.
- `RecurringIncomeScheduler.java`(신규): `@Scheduled(cron = "0 0 1 * * ?", zone = "Asia/Seoul")` 메서드와 `ApplicationReadyEvent` 리스너가 스위치가 켜졌을 때만 `runOnce()`를 부른다. `runOnce()`는 후보를 읽고 설정마다 `generate`를 부르며, 설정별 예외와 후보 조회 예외를 모두 잡아 로그만 남긴다. 기동 시 예외가 앱 기동을 실패시키지 않게 하기 위해서다.
- `RecurringIncomeRepository.findAllActiveKeys()`(가족·설정 UUID 쌍), `RecurringIncomeRunRepository.countByFamilyUuidAndProcessedDate(...)`를 더한다. `application.yml`에 `recurring-income.scheduler.enabled: ${RECURRING_INCOME_SCHEDULER_ENABLED:true}`, `application-test.yml`에 `false`를 둔다. 환경 변수 이름은 PR 본문의 배포 절차에 적고, 서버 주소·경로 같은 운영 정보는 적지 않는다.

### 4. 생성 통합 테스트

`RecurringIncomeGenerationIntegrationTest`(신규, 시각을 바꿀 수 있는 테스트 Clock 빈)에서 `RecurringIncomeScheduler.runOnce()`를 불러 확인한다. 월 합계는 `DashboardService.getMonthlyStats` 응답의 `monthlyIncome`으로 본다.

- 25일 설정을 25일에 저장하면 그날 기록 없음, 다음 달 25일 기록(REQ7). 25일 실행을 놓치고 26일에 돌면 거래일 25일 한 건, 다음 달 1일에 돌면 지난달 건 없음(REQ8). Clock을 UTC 전날 15:00(한국 자정)에 두면 한국 날짜로 판정한다.
- 같은 날 두 번 실행·두 스레드 동시 실행에서도 한 건(REQ5). 수동 수입과 자동 수입이 함께 월 합계에 잡히고, 자동 수입을 삭제한 뒤 재실행해도 다시 생기지 않음(REQ1, REQ5).
- 자동 수입 금액을 고친 뒤 다음 달은 설정 금액(REQ2). 26일에 금액만 고친 뒤 실행하면 25일 거래가 새 금액, 26일에 기록일을 24일로 바꾸면 이번 달 기록 없음·다음 달 24일(REQ11). 종료 뒤 다음 달 기록 없음, 기존 수입 보존(REQ7).
- 「급여」 삭제 뒤 실행하면 기본 수입 카테고리로 기록(REQ12). 25일 건을 26일에 보충하고 26일 건도 처리하면 활성 구성원마다 알림 한 개에 2건, 탈퇴 구성원은 알림 없음, (REQ9). 읽음 처리 트랜잭션이 알림을 읽은 뒤 생성기가 메시지를 2건으로 갱신·커밋하고, 그다음 읽음 처리가 커밋해도 메시지 2건과 읽음 true가 함께 남는다.
- 경쟁: `RecurringIncomeStorageIntegrationTest`의 가족 잠금 대기 방식처럼, 한 트랜잭션이 가족 잠금을 잡은 동안 다른 스레드에서 `generate`를 시작하고 그 사이 종료·금액 수정·「급여」 삭제를 각각 커밋한다. 종료면 기록 없음, 수정이면 새 금액, 삭제면 기본 수입 카테고리로 기록된다(REQ7, REQ11, REQ12).
- 실패 주입: `RecurringIncomeNotificationService`를 `@MockitoSpyBean`(선례 `RecurringExpenseSchedulerTest`)으로 두고 한 번만 예외를 던지게 한다. 그 실행은 수입·이력·알림이 함께 롤백되고 다음 `runOnce()`에서 성공한다. 스위치가 `false`이면 새벽 진입점이 `runOnce()`를 부르지 않는다.

### 5. 백엔드 문서

`backend/docs/data-schema.md`의 알림 테이블에 `processed_date`와 유일 키, `backend/docs/flow.md`에 반복 수입 자동 기록 흐름(후보 → 설정별 트랜잭션 → 알림 갱신, 스위치)을 더한다.

## 검증

```bash
# cwd: <repo root>
cd backend && ./gradlew test --tests "*RecurringIncomeScheduleTest" --tests "*RecurringIncomeGenerationIntegrationTest" --tests "*Notification*" --tests "*RecurringExpense*"
cd backend && ./gradlew qualityCheck test
backend/scripts/check-migrations-mysql.sh
python3 scripts/check-adr-links.py
```

## 변경 파일

| 파일 | 변경 |
| --- | --- |
| `backend/src/main/java/com/bifos/accountbook/recurring/domain/value/RecurringIncomeSchedule.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/recurring/application/service/RecurringIncomeGenerator.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/recurring/application/service/RecurringIncomeScheduler.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/recurring/domain/repository/RecurringIncomeRepository.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/recurring/domain/repository/RecurringIncomeRunRepository.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/recurring/infra/repository/jpa/RecurringIncomeJpaRepository.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/recurring/infra/repository/jpa/RecurringIncomeRunJpaRepository.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/recurring/infra/repository/impl/RecurringIncomeRepositoryImpl.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/recurring/infra/repository/impl/RecurringIncomeRunRepositoryImpl.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/income/application/service/IncomeService.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/notification/domain/value/NotificationType.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/notification/domain/entity/Notification.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/notification/application/service/BudgetAlertService.java` | 수정 (알림 종류 switch 에 새 종류 추가) |
| `backend/src/main/java/com/bifos/accountbook/notification/application/service/RecurringIncomeNotificationService.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/notification/domain/repository/NotificationRepository.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/notification/infra/repository/impl/NotificationRepositoryImpl.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/notification/infra/repository/jpa/NotificationJpaRepository.java` | 수정 |
| `backend/src/main/resources/db/migration/V20261201_1200__add_notification_processed_date.sql` | 신규 |
| `backend/src/main/resources/application.yml` | 수정 |
| `backend/src/test/resources/application-test.yml` | 수정 |
| `backend/src/test/java/com/bifos/accountbook/recurring/domain/value/RecurringIncomeScheduleTest.java` | 신규 |
| `backend/src/test/java/com/bifos/accountbook/recurring/application/service/RecurringIncomeGenerationIntegrationTest.java` | 신규 |
| `backend/src/test/java/com/bifos/accountbook/category/infra/CategoryTypeMigrationTest.java` | 수정 (H2 직전 스키마에 notifications 추가) |
| `backend/docs/data-schema.md` | 수정 |
| `backend/docs/flow.md` | 수정 |
| `backend/README.md` | 수정 (환경 변수 표에 자동 기록 스위치) |
