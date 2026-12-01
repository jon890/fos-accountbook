# Phase 05. 실제 MySQL 에서 마이그레이션과 경합을 검증한다

**Execution profile**: standard

## 목표

새 마이그레이션 둘을 MySQL 8.4 에 적용해 운영 스키마 검증으로 기동하고, 같은 MySQL 에서 조회와 쓰기의 경합, 같은 버전 목표 저장의 경합을 독립 연결로 확인한다.

**범위 외**: 운영 DB 적용과 이력 보장 시작 시각 기록은 배포 뒤 코디네이터가 한다(`remote-verification.md`).

## 컨텍스트

**요구사항**: REQ1, REQ3

**근거 문서**: `docs/features/spending-review/design.md` 의 「검증 전략」 의 「실제 DB 통합 테스트」, 「조회와 쓰기의 경합(MySQL)」, 「MySQL 마이그레이션 검증」 행

- `backend/scripts/check-migrations-mysql.sh` 는 MySQL 8.4 컨테이너를 띄우고 `bootRun`(local 프로파일, 운영과 같은 `ddl-auto: validate`)으로 기동을 확인한 뒤 컨테이너를 끈다. 종료 코드는 0 성공, 1 실패, 2 docker 문제다.
- 테스트는 H2 를 쓰고 Testcontainers 는 없다. `backend/build.gradle.kts` 의 `archTest` 처럼 태그로 고른 Test 작업을 추가할 수 있다.

## 의도 메모

- MySQL 테스트는 `@Tag("mysql")` 과 `@EnabledIfSystemProperty(named = "accountbook.mysql.url", matches = ".+")` 를 붙인다. 평소 `test` 에서는 건너뛰고, 새 Gradle 작업 `mysqlTest` 가 그 속성을 넘겨 실행한다.
- MySQL 테스트는 `@FosSpringBootTest` 를 쓰지 않는다. 그 정리 단계가 H2 전용 SQL(`SET REFERENTIAL_INTEGRITY`)을 실행하기 때문이다. `@SpringBootTest` 와 `@Import(MutableClock.Config.class)` 를 쓰고, 테스트마다 새 사용자·가족을 만들어 다른 데이터와 겹치지 않게 한다. 그 가족의 행은 `@AfterEach` 에서 지운다.
- 데이터소스는 시스템 속성 `accountbook.mysql.url`, `accountbook.mysql.username`, `accountbook.mysql.password` 를 받아 `@DynamicPropertySource` 로 `spring.datasource.*` 를 덮는다.
- 스크립트는 기동 확인 뒤 `bootRun` 앱(스케줄러 포함)을 먼저 끄고, 같은 컨테이너에 `mysqlTest` 를 돌린다.
- 상한 칸이 실제로 채워지는지(MySQL 에서 NULL 로 남지 않는지)도 확인한다. Flyway 가 이미 적용한 스키마를 쓰도록 테스트 속성은 `ddl-auto: validate`, `flyway.enabled: false` 다.
- 경합은 두 스레드가 각자 `TransactionTemplate` 으로 트랜잭션을 열고 `CountDownLatch` 로 커밋 직전에 멈춘다. 한쪽이 가족 잠금을 쥔 동안 다른 쪽이 기다리는지는 짧은 대기 뒤 미완료로 본다.

## 작업 항목

### 1. Gradle 작업

`backend/build.gradle.kts` 에 `mysqlTest`(태그 `mysql`, `accountbook.mysql.url` 등 속성 전달)를 추가하고 기본 `test` 는 태그 `mysql` 을 뺀다.

### 2. 스크립트

`backend/scripts/check-migrations-mysql.sh` 가 기동 확인 뒤 `./gradlew mysqlTest -Paccountbook.mysql.url=<컨테이너 URL>` 을 실행하고, 실패하면 종료 코드 1 이다. 머리 주석의 사용법과 종료 코드 설명을 고친다.

### 3. 이 phase 를 검증하는 MySQL 테스트

`backend/src/test/java/com/bifos/accountbook/mysql/SpendingReviewMysqlTest.java`:
- 100원 지출을 200원으로 고치는 트랜잭션을 커밋 직전에 멈추면, 중간 시각 조회가 기다리다가 커밋 뒤 200원, 롤백 뒤 100원을 낸다.
- 조회가 먼저 잠그면, 같은 시계 눈금에서 이어진 변경 뒤 같은 기준 시각으로 다시 읽어도 100원이고 다음 기준 시각에는 200원이다.
- 생성과 삭제에도 같은 두 검사를 한다.
- 쓰기 뒤 `families.expense_history_cutoff` 가 쓰기 시각으로 채워진다.
- 같은 버전의 월 목표 저장 둘을 함께 보내면 하나만 성공하고 다른 하나는 `MG001` 이다. 목표가 없는 달의 첫 저장 둘이 겹쳐도 `monthly_goals` 에 한 줄만 생긴다.

## 검증

```bash
cd backend && ./gradlew compileTestJava test --no-daemon --console=plain
backend/scripts/check-migrations-mysql.sh
```

첫 줄은 MySQL 테스트가 컴파일되고 기본 `test` 에서 빠지는지 보고, 둘째 줄이 실제 MySQL 에서 마이그레이션, 기동, 경합 테스트를 실행한다. 빌드는 orch `heavy-slot` 으로 감싼다.

## 변경 파일

| 파일 | 변경 |
|---|---|
| `backend/build.gradle.kts` | 수정 |
| `backend/scripts/check-migrations-mysql.sh` | 수정 |
| `backend/src/test/java/com/bifos/accountbook/mysql/SpendingReviewMysqlTest.java` | 신규 |
