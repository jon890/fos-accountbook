# Phase 01. 지출 쓰기가 가족 잠금 뒤 한 시각으로 이력을 남긴다

**Execution profile**: deep

## 목표

지출을 만들고 고치고 지우고 카테고리째 옮기는 모든 경로가 가족 행을 잠근 뒤 정한 시각 하나로 감사 시각과 고치기 전 값을 함께 쓴다. 시각 당시 합계(phase 02)가 되짚을 재료다.

**범위 외**: 시각 당시 합계 조회와 API 는 phase 02, MySQL 경합 테스트는 phase 05.

## 컨텍스트

**요구사항**: REQ1

**근거 문서**: `docs/features/spending-review/design.md` 의 「시각 당시 합계」, 「실패와 일관성」, `backend/docs/adr/ADR-B31-expense-revisions.md`, `backend/docs/adr/ADR-B21-business-date-asia-seoul.md`

- 지출 시각 칸은 `DATETIME(3)` 이다(`V1__init.sql`). MySQL 의 `expenses.updated_at` 에는 `ON UPDATE CURRENT_TIMESTAMP(3)` 이 있어, 문장이 이 칸을 직접 쓰지 않으면 DB 시계가 들어간다.
- 감사 시각은 `@EnableJpaAuditing`(`AccountBookApplication`) 의 기본 공급자라 JVM 시계를 직접 읽는다. `Clock` 빈은 `config/ClockConfig` 의 `Clock.systemDefaultZone()` 이다.
- 카테고리 삭제(`CategoryService.deleteCategory`)는 이미 `familyRepository.lockActiveByUuid` 로 가족을 잠근 뒤 `ExpenseService.moveExpensesToDefaultCategory` 를 부른다. 일괄 이동 JPQL(`ExpenseJpaRepository.moveExpenses`)은 `updated_at = CURRENT_TIMESTAMP` 다.
- 지출을 만드는 곳은 `ExpenseService.createExpense` 와 `RecurringExpenseGenerator.generate` 둘이다. 가족 삭제의 `softDeleteAllByFamilyUuid` 는 설계대로 이력을 남기지 않는다.
- 이미 영속 상태인 `Family` 를 JPQL 잠금 쿼리로 다시 읽으면 Hibernate 가 같은 인스턴스를 돌려줘 칸 값이 갱신되지 않는다. 그래서 상한 칸은 스칼라 native 쿼리로 잠그며 읽고 native UPDATE 로 쓴다.
- ArchUnit: `@Transactional` 은 application 패키지에만, application·presentation 은 인자 없는 `LocalDateTime.now()` 를 부르지 않는다. shared 는 도메인 패키지에 의존하지 않는다.

## 의도 메모

- `ExpenseHistoryClock` 은 열린 트랜잭션 안에서만 부른다(`Propagation.MANDATORY`). 조회 쪽 잠금, 상한 계산, 밀리초 내림도 이 클래스 한 곳에 둔다(`lockForRead`, `confirmRead`).
- 「가족 없음」 과 「상한 NULL」 을 구분한다. 잠금 조회는 가족이 없으면 빈 `Optional`, 있으면 상한 값(NULL 가능)을 담은 `ExpenseHistoryCutoff` 를 돌려준다. 상한 갱신은 `GREATEST` 대신 `CASE WHEN cutoff IS NULL OR cutoff < :at` 로 쓴다. MySQL 의 `GREATEST` 는 NULL 을 돌려준다.
- 상한 갱신 UPDATE 는 `updated_at = updated_at` 을 함께 써서 MySQL 의 `ON UPDATE CURRENT_TIMESTAMP` 가 가족의 수정 시각(응답의 `updatedAt`)을 바꾸지 않게 한다.
- 일괄 이동은 지운 지출까지 옮긴다(기존 UPDATE 가 상태를 보지 않는다). 잠그고 이력을 남기는 집합도 같은 조건(카테고리만, 상태 무관)이다. 다르면 지운 지출이 이력 없이 수정 시각만 올라 그 가족의 합계가 `tracked: false` 가 된다.
- 시각은 밀리초로 내린다. DB 가 소수부를 반올림하면 정한 시각보다 큰 값이 저장될 수 있기 때문이다.
- 한 트랜잭션 안에서 같은 가족의 쓰기 시각은 처음 정한 하나를 다시 쓴다(카테고리 삭제가 여러 지출을 옮겨도 한 시각).
- 상한 칸은 엔티티에 `insertable = false, updatable = false` 로만 매핑한다. H2 스키마에 칸이 생기게 하면서, 가족 엔티티가 다른 이유로 저장될 때 낡은 값으로 덮지 않게 하려는 것이다.
- 이력 행은 내부 기록이라 `uuid` 를 두지 않는다. 설계의 표가 정한 칸만 둔다. 보장 시작 시각 테이블도 단일 행이라 `id` 하나만 둔다.

## 작업 항목

### 1. 마이그레이션과 엔티티

- `backend/src/main/resources/db/migration/V20261202_1200__create_expense_revisions.sql`:
  `families.expense_history_cutoff DATETIME(3) NULL`, `expense_revisions`(id, expense_uuid, family_uuid, changed_at DATETIME(3), amount DECIMAL(15,2), date DATETIME(3), category_uuid, exclude_from_budget, status VARCHAR(20); 색인 `(expense_uuid, changed_at)`, `(family_uuid, changed_at)`), `expense_history_guarantees`(id TINYINT PK, started_at DATETIME(3) NOT NULL), `expenses` 색인 `(family_uuid, updated_at)`. 지난 지출의 이력은 만들지 않는다. 백틱 규칙은 ADR-B15 를 따른다.
- `expense/domain/entity/ExpenseRevision.java`, `expense/domain/entity/ExpenseHistoryGuarantee.java` 와 저장소 둘(`ExpenseRevisionRepository`, `ExpenseHistoryGuaranteeRepository` 의 domain 인터페이스, infra 구현과 JPA). 보장 테이블의 id 는 `SMALLINT` 다(엔티티 `Short` 와 운영 스키마 검증이 맞게). `Expense` 의 `@Table` 색인에 `(family_uuid, updated_at)` 를 추가한다.
- `Family` 에 읽기 전용 `expenseHistoryCutoff` 칸을 둔다.

### 2. 감사 시각 공급자

- `shared/utils/AuditTime.java`: 트랜잭션에 묶은 쓰기 시각을 보관한다(`TransactionSynchronizationManager` 자원, 완료 시 해제).
- `config/AuditingConfig.java`: `DateTimeProvider` 빈이 묶인 시각이 있으면 그것을, 없으면 `LocalDateTime.now(clock)` 을 밀리초로 내려 준다. `@EnableJpaAuditing(dateTimeProviderRef = ...)` 로 연결한다(애플리케이션 클래스의 애노테이션을 옮긴다).

### 3. 가족별 지출 시각

- `FamilyRepository` 에 `lockExpenseHistoryCutoff(familyUuid)`(native `SELECT expense_history_cutoff ... FOR UPDATE`, 가족이 없으면 빈 값)와 `advanceExpenseHistoryCutoff(familyUuid, at)`(native UPDATE, 지금 값과 `at` 중 큰 값)을 추가한다.
- `family/domain/value/ExpenseHistoryCutoff.java`: 상한 값 record.
- `family/application/service/ExpenseHistoryClock.java`: `beginWrite(familyUuid)` 가 잠금 → `max(지금 시계, 상한 + 1ms)` → 상한 갱신 → `AuditTime` 에 묶기 → 시각 반환을 한다. 같은 트랜잭션의 두 번째 호출은 묶인 시각을 돌려준다. 가족이 없으면 `FAMILY_NOT_FOUND`.

### 4. 지출 쓰기 경로

- `ExpenseService.createExpense`: 저장 전에 `beginWrite`.
- `updateExpense`, `deleteExpense`: `beginWrite` 뒤 지출 행을 잠가 다시 읽고(`ExpenseRepository.lockActiveByUuid`, PESSIMISTIC_WRITE 와 refresh), 바꾸기 직전 값을 `ExpenseRevision` 으로 저장한 뒤 바꾼다. 설명만 바꿔도 남긴다.
- `moveExpensesToDefaultCategory`: `beginWrite` 뒤 옮길 지출을 UUID 순으로 잠그고 행마다 이력을 남긴 뒤, 일괄 UPDATE 가 `updated_at` 을 넘긴 시각으로 쓴다(`CURRENT_TIMESTAMP` 제거).
- `RecurringExpenseGenerator.generate`: 저장 전에 `beginWrite`.

### 5. 이 phase 를 검증하는 테스트

- `backend/src/test/java/com/bifos/accountbook/shared/MutableClock.java`: 테스트가 시각을 옮기는 `Clock`.
- `backend/src/test/java/com/bifos/accountbook/expense/application/service/ExpenseRevisionTest.java`: 고정 시계로 만들기는 이력 없음·만든 시각=수정 시각=시계, 금액·설명만·달 옮기기·예산 제외 고치기와 지우기는 바꾸기 전 값 한 줄과 수정 시각=바꾼 시각, 카테고리 삭제는 옮긴 지출마다 한 줄과 수정 시각=바꾼 시각, 같은 시계 눈금의 연속 쓰기는 1ms 씩 커지는 시각, 시계를 뒤로 옮긴 쓰기도 상한 다음 밀리초, 반복지출 생성은 이력 없음과 상한 갱신을 본다.

## 검증

```bash
cd backend && ./gradlew qualityCheck test --no-daemon --console=plain
```

마이그레이션은 phase 05 의 `backend/scripts/check-migrations-mysql.sh` 가 MySQL 에 적용해 본다.

## 변경 파일

| 파일 | 변경 |
|---|---|
| `backend/src/main/resources/db/migration/V20261202_1200__create_expense_revisions.sql` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/AccountBookApplication.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/config/AuditingConfig.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/shared/utils/AuditTime.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/family/domain/entity/Family.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/family/domain/repository/FamilyRepository.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/family/infra/repository/impl/FamilyRepositoryImpl.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/family/infra/repository/jpa/FamilyJpaRepository.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/family/domain/value/ExpenseHistoryCutoff.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/family/application/service/ExpenseHistoryClock.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/expense/domain/entity/Expense.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/expense/domain/entity/ExpenseRevision.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/expense/domain/entity/ExpenseHistoryGuarantee.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/expense/domain/repository/ExpenseRepository.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/expense/domain/repository/ExpenseRevisionRepository.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/expense/infra/repository/impl/ExpenseRepositoryImpl.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/expense/infra/repository/impl/ExpenseRevisionRepositoryImpl.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/expense/infra/repository/jpa/ExpenseJpaRepository.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/expense/infra/repository/jpa/ExpenseRevisionJpaRepository.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/expense/infra/repository/jpa/ExpenseHistoryGuaranteeJpaRepository.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/expense/domain/repository/ExpenseHistoryGuaranteeRepository.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/expense/infra/repository/impl/ExpenseHistoryGuaranteeRepositoryImpl.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/expense/application/service/ExpenseService.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/recurring/application/service/RecurringExpenseGenerator.java` | 수정 |
| `backend/src/test/java/com/bifos/accountbook/shared/MutableClock.java` | 신규 |
| `backend/src/test/java/com/bifos/accountbook/expense/application/service/ExpenseRevisionTest.java` | 신규 |
