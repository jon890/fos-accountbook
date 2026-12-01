# Phase 04. 목표 대비 진행 API, 연동 토큰 허용, 백엔드 문서

**Execution profile**: standard

## 목표

`GET /api/v1/families/{familyUuid}/monthly-goals/{month}/progress` 가 카테고리마다 목표, 쓴 금액, 남은 금액, 비율과 초과 여부를 서버에서 계산해 돌려준다. 새 경로 셋을 연동 토큰 허용 목록에 넣고 백엔드 문서를 코드와 맞춘다.

**범위 외**: 플러그인 도구와 스킬은 A2 다.

## 컨텍스트

**요구사항**: REQ3, REQ4

**근거 문서**: `docs/features/spending-review/design.md` 의 「책임과 경계」, 「목표 대비 진행」, 「연동 토큰 허용 목록」, 「실패와 일관성」 의 문서 줄, `backend/docs/adr/ADR-B26-monthly-budget-is-total.md`, `backend/docs/adr/ADR-B18-agent-integration-token.md`

- 예산 대상 조건은 `DashboardRepositoryImpl` 의 `getMonthlyExpenseAmount` 와 `getMonthlyLivingExpenseAmount` 에 따로 적혀 있다. 예산 알림 쿼리(`ExpenseJpaRepository.sumAmountByFamilyUuidAndDateBetween`)는 바꾸지 않는다.
- 허용 목록 코드는 `config/security/ApiTokenAccessPolicy`, 테스트는 `ApiTokenAccessPolicyTest`, 문서는 `backend/docs/flow.md` 의 「7. 연동 토큰으로 부르기」 절이다.
- phase 03 이 만든 `MonthlyGoalService`, `MonthlyGoalRepository` 를 쓴다.

## 의도 메모

- 예산 대상 조건은 `DashboardRepositoryImpl` 안의 private 메서드 하나(예산 대상 지출의 where 조건 묶음)로 모아 세 쿼리가 함께 쓴다. 결과가 바뀌지 않는 정리이고 기존 대시보드 테스트가 지킨다.
- `percent` 는 `spent × 100 ÷ goal` 을 `RoundingMode.CEILING` 으로 정수로 낸다. `over80` 은 `spent × 100 > goal × 80` 이다. 모두 `BigDecimal` 이다(ADR-B07).
- 진행은 지난 달도 읽는다(달 검사 없음). 목표가 없는 달은 버전 0 과 빈 항목이다.

## 작업 항목

### 1. 예산 대상 조건 모으기와 카테고리별 합계

`DashboardRepositoryImpl` 에 예산 대상 조건 메서드를 두고 `getMonthlyExpenseAmount`, `getMonthlyLivingExpenseAmount` 가 쓰게 바꾼다. `DashboardRepository.getMonthlyBudgetExpenseAmountsByCategory(familyUuid, year, month)` 를 추가한다(카테고리 UUID 값별 합계).

### 2. 진행 서비스와 컨트롤러

- `MonthlyGoalService.getProgress(userUuid, familyUuid, month)`: `@ValidateFamilyAccess`. 항목마다 `categoryUuid`, `categoryName`(지운 카테고리면 null), `goal`, `spent`(합계에 없으면 0), `remaining`, `over`, `percent`(목표 0 이면 null), `over80`, `over100`.
- `monthlygoal/application/dto/MonthlyGoalProgressResponse.java`, `MonthlyGoalProgressItem.java`.
- `MonthlyGoalController` 에 GET `/{month}/progress`.

### 3. 연동 토큰 허용 목록

`ApiTokenAccessPolicy` 에 월 목표 GET·PUT, 진행 GET, 시각 당시 합계 GET 을 추가한다. `ApiTokenAccessPolicyTest` 에 새 경로 넷의 통과와 월 목표 DELETE·POST, 진행 PUT, 다른 대시보드 경로(`/dashboard/stats/monthly`)의 거절을 추가한다.

### 4. 문서

- `backend/docs/flow.md`: 허용 목록 표에 세 경로를 추가한다.
- `backend/docs/adr/ADR-B18-agent-integration-token.md`: 결정 문장에 월 목표 읽기·통째 바꾸기, 진행, 시각 당시 합계 조회를 추가하고 갱신 날짜를 붙인다. 제목이 바뀌면 `backend/docs/adr/INDEX.md` 줄도 고친다.
- `backend/docs/data-schema.md`: `monthly_goals`, `monthly_goal_items`, `expense_revisions`, `expense_history_guarantees`, `families.expense_history_cutoff`, `expenses` 색인을 추가한다. 이력 보장 시작 시각을 운영에서 기록하고 롤백 때 지우는 방법을 그 테이블 설명에 둔다.
- `backend/docs/code-architecture.md`: 도메인 목록에 `monthlygoal` 을 추가한다.

### 5. 이 phase 를 검증하는 테스트

`backend/src/test/java/com/bifos/accountbook/monthlygoal/presentation/controller/MonthlyGoalProgressTest.java`:
- 거래 제외, 카테고리 제외, 반복지출 생성, 지운 지출이 `spent` 에서 빠진다.
- 목표 100,000원에 80,000원은 `over80` 거짓·`percent` 80, 80,001원은 참·81, 목표 초과는 `over100` 참과 `over`, 목표 0 원은 `percent` null 이다.
- 지운 카테고리 항목은 이름 null·`spent` 0 이다. 지난 달도 읽는다. 목표 없는 달은 빈 항목이다.
- 카테고리별 합(`getMonthlyBudgetExpenseAmountsByCategory`)의 전체 합이 `budget-summary` 의 예산 합계와 같다.

## 검증

```bash
cd backend && ./gradlew test --tests "*MonthlyGoalProgressTest*" --tests "*ApiTokenAccessPolicyTest*" --tests "*Dashboard*" --no-daemon --console=plain
cd backend && ./gradlew qualityCheck --no-daemon --console=plain
python3 scripts/check-adr-links.py
cd frontend && pnpm lint:md
cd backend && ./gradlew test --no-daemon --console=plain
```

`check-adr-links.py` 는 저장소 루트에서 실행한다. `pnpm lint:md` 는 지시서가 정한 md 검사다.

```bash
cd backend && ./gradlew qualityCheck --no-daemon --console=plain
```

## 변경 파일

| 파일 | 변경 |
|---|---|
| `backend/src/main/java/com/bifos/accountbook/dashboard/domain/repository/DashboardRepository.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/dashboard/infra/repository/impl/DashboardRepositoryImpl.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/monthlygoal/application/service/MonthlyGoalService.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/monthlygoal/application/dto/MonthlyGoalProgressResponse.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/monthlygoal/application/dto/MonthlyGoalProgressItem.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/monthlygoal/presentation/controller/MonthlyGoalController.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/config/security/ApiTokenAccessPolicy.java` | 수정 |
| `backend/src/test/java/com/bifos/accountbook/config/security/ApiTokenAccessPolicyTest.java` | 수정 |
| `backend/src/test/java/com/bifos/accountbook/monthlygoal/presentation/controller/MonthlyGoalProgressTest.java` | 신규 |
| `backend/docs/flow.md` | 수정 |
| `backend/docs/adr/ADR-B18-agent-integration-token.md` | 수정 |
| `backend/docs/adr/INDEX.md` | 수정 |
| `backend/docs/data-schema.md` | 수정 |
| `backend/docs/code-architecture.md` | 수정 |
