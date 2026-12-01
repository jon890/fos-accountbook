# Phase 02. 시각 당시 예산 합계 API

**Execution profile**: deep

## 목표

`GET /api/v1/families/{familyUuid}/dashboard/budget-total-as-of?month=YYYY-MM&at=<ISO 8601>` 가 `month`, `at`, `total`, `tracked` 를 돌려준다. 리뷰가 지난 리뷰 뒤 바뀐 지난달 합계를 내는 재료다.

**범위 외**: 지출 이력 쓰기는 phase 01, 연동 토큰 허용은 phase 04, MySQL 경합 테스트는 phase 05.

## 컨텍스트

**요구사항**: REQ1

**근거 문서**: `docs/features/spending-review/design.md` 의 「시각 당시 합계」, `backend/docs/adr/ADR-B31-expense-revisions.md`, `backend/docs/adr/ADR-B26-monthly-budget-is-total.md`

- phase 01 이 만든 것: `ExpenseHistoryClock`, `FamilyRepository.lockExpenseHistoryCutoff`·`advanceExpenseHistoryCutoff`, `expense_revisions`, `expense_history_guarantees`.
- 예산 대상 조건의 원본은 `DashboardRepositoryImpl.getMonthlyExpenseAmount` 다. 거래 제외, 활성 카테고리의 예산 제외, 반복지출 생성분, 지운 지출을 뺀다. 지운 카테고리는 LEFT JOIN 에서 빠져 제외가 아닌 것으로 센다.
- 컨트롤러 패턴은 `DashboardController.getBudgetSummary` 를 따른다.

## 의도 메모

- 당시 상태 계산은 native SQL 한 문장이다. 지출마다 `changed_at > T` 인 이력 가운데 `(changed_at, id)` 가 가장 이른 줄을 상관 서브쿼리 `LIMIT 1` 로 골라 LEFT JOIN 한다. 같은 문장이 합계와 「`created_at <= T` 이고 `updated_at > T` 인데 고른 이력이 없는 지출 수」 를 함께 낸다. H2(MySQL 모드)와 MySQL 둘 다에서 돈다.
- 지출마다 당시 값은 금액, 거래일, 카테고리, 거래 예산 제외, 상태를 고른 이력 줄에서(없으면 지금 행에서) 쓴다. 반복지출 여부(`recurring_expense_uuid`)는 바뀌지 않으므로 지금 행으로 본다. `created_at <= T` 인 지출만 센다. 카테고리의 예산 제외는 당시 카테고리 UUID 의 지금 설정이고, 지운 카테고리는 제외가 아닌 것으로 센다.
- 예산 대상 조건의 사본이 하나 늘므로 `getMonthlyExpenseAmount` 와 `ExpenseJpaRepository.sumAmountByFamilyUuidAndDateBetween` 의 「함께 고친다」 주석에 이 쿼리를 추가한다.
- 가족 잠금, 기준 시각 상한, 밀리초 내림은 `ExpenseHistoryClock.lockForRead`, `confirmRead`, `now` 를 쓴다.
- 트랜잭션은 `READ_COMMITTED` 로 연다. 가족 잠금을 얻은 뒤의 문장이 그 시점까지 커밋된 쓰기를 읽게 하려는 것이다.
- 보장 시작 시각이 없거나 T 가 그보다 이르면 합계를 계산하지 않고 `tracked: false`, `total: null` 이다. 상한 갱신은 그대로 한다.
- 응답 `at` 은 `Clock` 의 시간대 오프셋을 붙인 ISO 8601 이다.

## 작업 항목

### 1. 당시 합계 쿼리

`DashboardRepository.getBudgetTotalAsOf(familyUuid, monthStart, nextMonthStart, at)` 를 추가하고 `DashboardRepositoryImpl` 에서 `EntityManager` native 쿼리로 구현한다. 반환은 합계와 누락 수를 담은 record 다. 보장 시작 시각은 phase 01 의 `ExpenseHistoryGuaranteeRepository.findStartedAt()` 으로 읽는다.

### 2. 서비스와 컨트롤러

- `DashboardService.getBudgetTotalAsOf(userUuid, familyUuid, month, at)`: `@ValidateFamilyAccess`, `@Transactional(isolation = READ_COMMITTED)`. 순서는 가족 잠금 → `ceiling = max(지금 시계, 상한)` → `at` 이 있으면 시계 시간대 `LocalDateTime` 으로 바꿔 밀리초로 내리고 `ceiling` 보다 뒤면 `INVALID_INPUT_VALUE`, 없으면 `T = ceiling` → `month` 가 없으면 T 의 한국 날짜의 달 → 보장 확인 → 쿼리 → 상한을 T 로 올리기다.
- `dashboard/application/dto/BudgetTotalAsOfResponse.java`: `month`(YYYY-MM), `at`(OffsetDateTime), `total`(BigDecimal, null 가능), `tracked`.
- `DashboardController` 에 GET `/budget-total-as-of` 를 추가한다. `at` 은 문자열로 받아 `DateTimeFormatter.ISO_ZONED_DATE_TIME` 으로 읽어 오프셋이 없으면 거절하고 `[Asia/Seoul]` 꼬리는 받는다. `month` 형식이 틀리면 `INVALID_INPUT_VALUE`.

### 3. 이 phase 를 검증하는 테스트

`backend/src/test/java/com/bifos/accountbook/dashboard/presentation/controller/BudgetTotalAsOfTest.java` (MockMvc, `MutableClock`):
- 보장 시작을 넣고 만들기, 금액 고치기, 달 옮기기, 카테고리 옮기기, 거래 예산 제외 바꾸기, 지우기, 카테고리 삭제의 앞뒤 시각으로 물은 합계가 그때의 값이다.
- 설명만 고친 뒤의 앞 시각 조회는 `tracked: true` 다.
- `at` 없이 물은 `total` 이 `budget-summary` 의 예산 합계와 같고 응답에 `at` 과 `month` 가 있다.
- 오프셋 없는 `at`, 미래 `at`, 틀린 `month` 는 400 이다. `[Asia/Seoul]` 꼬리가 붙은 `at` 은 받는다.
- 보장 시작이 없거나 `at` 이 그보다 이르면 `tracked: false`, `total: null` 이다. 이력 없이 수정 시각만 오른 지출(테스트가 native UPDATE 로 만든다)이 있으면 `tracked: false` 다.
- 조회한 뒤 같은 시계 눈금의 쓰기는 조회 시각보다 뒤 시각을 받아, 같은 `at` 으로 다시 물어도 합계가 그대로다.
- 다른 가족 구성원이 아닌 사용자는 403 이다.

## 검증

```bash
cd backend && ./gradlew test --tests "*BudgetTotalAsOfTest*" --tests "*DashboardControllerTest*" --no-daemon --console=plain
cd backend && ./gradlew qualityCheck --no-daemon --console=plain
```

## 변경 파일

| 파일 | 변경 |
|---|---|
| `backend/src/main/java/com/bifos/accountbook/dashboard/domain/repository/DashboardRepository.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/dashboard/domain/repository/projection/BudgetTotalAsOfProjection.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/dashboard/infra/repository/impl/DashboardRepositoryImpl.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/expense/infra/repository/jpa/ExpenseJpaRepository.java` | 수정 (주석) |
| `backend/src/main/java/com/bifos/accountbook/dashboard/application/service/DashboardService.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/dashboard/application/dto/BudgetTotalAsOfResponse.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/dashboard/presentation/controller/DashboardController.java` | 수정 |
| `backend/src/test/java/com/bifos/accountbook/dashboard/presentation/controller/BudgetTotalAsOfTest.java` | 신규 |
