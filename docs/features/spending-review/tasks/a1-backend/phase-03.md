# Phase 03. 월 목표 저장과 조회 API

**Execution profile**: deep

## 목표

`GET`·`PUT /api/v1/families/{familyUuid}/monthly-goals/{month}` 로 가족의 한 달 목표를 통째로 읽고 바꾼다. 낡은 버전의 저장은 409 `MG001` 로 거절하고 그때의 목표를 함께 돌려준다.

**범위 외**: 목표 대비 진행은 phase 04, 같은 버전 저장 경합의 MySQL 테스트는 phase 05.

## 컨텍스트

**요구사항**: REQ3

**근거 문서**: `docs/features/spending-review/design.md` 의 「월 목표 데이터」, 「월 목표 API」, 「실패와 일관성」, `backend/docs/adr/ADR-B30-monthly-goals.md`, `backend/docs/adr/ADR-B02-uuid-dual-key.md`

- 모듈 배치와 서비스 모양은 `budgetitem` 모듈(`BudgetItemService`, `BudgetItemController`, `BudgetItemRequest`)을 따른다. 항목을 지운 뒤 같은 카테고리를 다시 넣는 순서도 `updateBudgetItem` 과 같다(벌크 삭제 뒤 저장).
- 가족 잠금은 `FamilyRepository.lockActiveByUuid` 를 쓴다(반복 수입과 카테고리 삭제가 쓰는 것).
- 카테고리 검증은 `CategoryService.validateAndFindCached(familyUuid, uuid, CategoryType.EXPENSE)` 이고, 예산 제외 여부는 돌아온 `CategoryResponse.isExcludeFromBudget()` 이다. 가족의 활성 카테고리 목록은 `getFamilyCategoriesEntity` 다.
- `GlobalExceptionHandler` 는 `BusinessException` 의 `parameters` 를 디버그 모드에서만 내보낸다. 409 에 현재 목표를 늘 담으려면 오류 응답에 새 칸이 필요하다.
- 확정한 사람의 이름은 `UserService.getUser(uuid).getName()` 이다.

## 의도 메모

- 오류 응답의 새 칸 이름은 성공 응답과 같은 `data` 다. `BusinessException.withData(Object)` 로 넣고 `ApiErrorResponse.data` 로 내보낸다. 다른 오류에는 칸이 없다(`NON_NULL`).
- 「새로 넣거나 값을 고칠 카테고리」 는 같은 달 기존 항목과 카테고리, 금액, 근거가 모두 같지 않은 항목이다. 그대로 둔 항목은 카테고리 검증을 하지 않아, 지운 카테고리와 예산 제외로 바뀐 카테고리의 기존 항목을 보존할 수 있다.
- `replaceMonthlyGoal` 은 `@Transactional(isolation = READ_COMMITTED)` 다. `@ValidateFamilyAccess` 가 트랜잭션 안에서 먼저 `family_members` 를 읽어, MySQL 기본(REPEATABLE READ)이면 그때 스냅샷이 잡혀 가족 잠금 뒤에도 낡은 목표를 읽는다. 그러면 첫 저장 둘이 겹칠 때 유일 키 오류가 나고 같은 버전 저장 둘이 모두 성공한다. MySQL 경합은 phase 05 가 확인한다.
- 달 검사(MG002)는 가족 잠금 전에, 버전 검사(MG001)는 잠금 뒤에 한다. 확정 시각은 `Clock` 의 `LocalDateTime` 으로 저장하고 응답에서 시계 시간대 오프셋을 붙인다.
- 근거는 필수이고 1~200자, 줄바꿈(`\r`, `\n`) 없음이다. 금액은 0 이상 정수다(`@Digits(fraction = 0)`).

## 작업 항목

### 1. 마이그레이션과 엔티티

- `backend/src/main/resources/db/migration/V20261202_1300__create_monthly_goals.sql`: `monthly_goals`(id, uuid, family_uuid, `year_month`, version INT, confirmed_by_user_uuid, confirmed_at DATETIME(3), created_at, updated_at; 유일 `(family_uuid, year_month)`), `monthly_goal_items`(id, uuid, monthly_goal_uuid, category_uuid, amount DECIMAL(15,2), reason VARCHAR(200); 유일 `(monthly_goal_uuid, category_uuid)`).
- `monthlygoal/domain/entity/MonthlyGoal.java`, `MonthlyGoalItem.java`, `monthlygoal/domain/repository/MonthlyGoalRepository.java`, infra 구현과 JPA 저장소.

### 2. 오류 코드와 오류 응답

- `ErrorCode` 에 `MONTHLY_GOAL_VERSION_CONFLICT(409, "MG001")`, `MONTHLY_GOAL_MONTH_NOT_EDITABLE(400, "MG002")`, `MONTHLY_GOAL_CATEGORY_EXCLUDED(400, "MG003")` 를 추가한다.
- `BusinessException` 에 `data` 를, `ApiErrorResponse` 에 `data` 칸을, `GlobalExceptionHandler.handleBusinessException` 에 그 전달을 추가한다.

### 3. 서비스와 컨트롤러

- `monthlygoal/application/service/MonthlyGoalService.java`: `getMonthlyGoal(userUuid, familyUuid, month)`(저장 전이면 버전 0, 빈 항목), `replaceMonthlyGoal(userUuid, familyUuid, month, request)`(설계 「PUT 의 검사와 거절」 표 순서, 성공하면 GET 과 같은 모양). 둘 다 `@ValidateFamilyAccess`.
- `monthlygoal/application/dto/MonthlyGoalResponse.java`, `MonthlyGoalItemResponse.java`, `ReplaceMonthlyGoalRequest.java`(`expectedVersion` 필수, `items` 필수 목록, 항목은 `categoryUuid`, `amount`, `reason`).
- `monthlygoal/presentation/controller/MonthlyGoalController.java`: `/api/v1/families/{familyUuid}/monthly-goals/{month}` 의 GET·PUT. `month` 형식 오류는 `INVALID_INPUT_VALUE`.

### 4. 이 phase 를 검증하는 테스트

`backend/src/test/java/com/bifos/accountbook/monthlygoal/presentation/controller/MonthlyGoalControllerTest.java` (MockMvc, `MutableClock`):
- 저장 전 GET 은 버전 0, 빈 항목, 확정 칸 null 이다. 저장 뒤 GET 은 항목, 확정한 사람 이름, `confirmedByMe`, 오프셋이 붙은 `confirmedAt` 이다. 다시 저장하면 바뀌고 버전이 오른다. 빈 `items` 저장은 항목을 없애고 버전을 올린다. 금액 0 은 받는다.
- 낡은 버전은 409 `MG001` 이고 `data` 에 지금 목표가 있으며 아무것도 바뀌지 않는다.
- 지난 달과 다다음 달은 `MG002`, 예산 제외 카테고리는 `MG003`, 다른 가족의 카테고리와 수입 카테고리는 지금 카테고리 오류, 중복 카테고리·음수·소수·201자 근거·줄바꿈 근거는 400 이다.
- 지운 카테고리와 예산 제외로 바뀐 카테고리의 기존 항목은 같은 금액·근거로 보내면 저장되고, 값을 바꾸면 거절된다. 지운 카테고리 항목은 이름이 null 이다.
- 다른 가족 사용자와 탈퇴한 구성원은 403 이다. 저장 앞뒤로 월 예산과 예산 항목 한도가 같다.

## 검증

```bash
cd backend && ./gradlew test --tests "*MonthlyGoalControllerTest*" --tests "*GlobalExceptionHandler*" --no-daemon --console=plain
cd backend && ./gradlew qualityCheck --no-daemon --console=plain
```

## 변경 파일

| 파일 | 변경 |
|---|---|
| `backend/src/main/resources/db/migration/V20261202_1300__create_monthly_goals.sql` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/monthlygoal/domain/entity/MonthlyGoal.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/monthlygoal/domain/entity/MonthlyGoalItem.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/monthlygoal/domain/repository/MonthlyGoalRepository.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/monthlygoal/infra/repository/impl/MonthlyGoalRepositoryImpl.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/monthlygoal/infra/repository/jpa/MonthlyGoalJpaRepository.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/monthlygoal/infra/repository/jpa/MonthlyGoalItemJpaRepository.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/monthlygoal/application/service/MonthlyGoalService.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/monthlygoal/application/dto/MonthlyGoalResponse.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/monthlygoal/application/dto/MonthlyGoalItemResponse.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/monthlygoal/application/dto/ReplaceMonthlyGoalRequest.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/monthlygoal/presentation/controller/MonthlyGoalController.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/shared/exception/ErrorCode.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/shared/exception/BusinessException.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/shared/exception/GlobalExceptionHandler.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/shared/dto/ApiErrorResponse.java` | 수정 |
| `backend/src/test/java/com/bifos/accountbook/monthlygoal/presentation/controller/MonthlyGoalControllerTest.java` | 신규 |
