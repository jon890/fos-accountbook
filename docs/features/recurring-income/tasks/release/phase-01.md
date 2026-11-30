# Phase 01. 반복 수입 설정 API

**Execution profile**: standard

## 목표

가족의 활성 구성원이 반복 수입 설정을 등록·목록 조회·수정·종료하는 REST API를 연다. 목록은 요청 월의 처리 여부를 함께 준다.

**범위 외**: 자동 기록, 알림(phase 02), 웹(phase 03~05), MCP와 연동 토큰 허용 경로(후속 PR).

## 컨텍스트

1단계 PR #543(main `1173bf58`)이 `RecurringIncome`, `RecurringIncomeRun`, `RecurringIncomeSchedule`(말일은 `storedDay=0`), 저장소와 `RecurringIncomeService`(등록·수정·종료, 가족 행 잠금 `FamilyRepository.lockActiveByUuid`, 다음 한국 업무 날짜 적용)를 넣었다. 이 phase는 그 서비스 위에 조회와 API 계층을 더한다.

- 기존 API 관례: `backend/src/main/java/com/bifos/accountbook/recurring/presentation/controller/RecurringExpenseController.java`. POST 201, PUT·GET·DELETE 200, 본문은 `ApiSuccessResponse`.
- 카테고리 표시: `CategoryInfo.from(Category)`, 가족 카테고리 목록은 `CategoryService.getFamilyCategoriesEntity(familyUuid)`.
- 연동 토큰 허용 목록 `backend/src/main/java/com/bifos/accountbook/config/security/ApiTokenAccessPolicy.java`에는 이번 PR에서 수입 설정 경로를 넣지 않는다(설계 「마이그레이션과 PR 경계」).

**요구사항**: REQ1, REQ3, REQ7, REQ10, REQ11

**근거 문서**: `docs/features/recurring-income/spec.md`, `docs/features/recurring-income/design.md`, `backend/docs/adr/ADR-B28-recurring-income-processing.md`

## 의도 메모

- 일정은 API에서 `schedule: { kind, dayOfMonth }`로 묶는다. `kind=DAY_OF_MONTH`는 `dayOfMonth` 1~31이 필수, `kind=LAST_DAY`는 `dayOfMonth`를 받지 않는다(값이 오면 400). 응답의 `LAST_DAY`는 `dayOfMonth: null`이다.
- 서비스가 엔티티를 직접 돌려주지 않도록 응답용 application DTO를 둔다(`backend/CLAUDE.md` 금지사항). 1단계 통합 테스트가 엔티티 반환에 기대면 같은 커밋에서 고친다.
- 목록의 처리 여부는 설정마다 `exists` 쿼리를 날리지 않고 요청 월의 처리 행을 한 번에 읽는다.

## 작업 항목

### 1. 일정 값과 응답 DTO

- `recurring/domain/value/RecurringIncomeScheduleKind.java`(신규): `DAY_OF_MONTH`, `LAST_DAY`.
- `RecurringIncomeSchedule`에 `static of(RecurringIncomeScheduleKind kind, Integer dayOfMonth)`(규칙 위반은 `INVALID_INPUT_VALUE`), `kind()`, `dayOfMonthOrNull()`을 더한다. `storedDay` 표현은 유지한다.
- `recurring/application/dto/RecurringIncomeInfo.java`(신규 record): uuid, name, amount, categoryUuid, `CategoryInfo category`(가족 목록에 없으면 null), kind, dayOfMonth, processedForMonth.

### 2. 서비스 조회와 반환 형식

- `RecurringIncomeService`: `create`·`update`가 `RecurringIncomeInfo`를 돌려준다(처리 여부는 한국 시간 이번 달 기준). `end`는 그대로 둔다.
- `getAll(userUuid, familyUuid, YearMonth month)`(읽기 트랜잭션): `familyValidationService.validateFamilyAccess`로 활성 구성원만 허용하고 활성 설정을 이름순이 아닌 생성 순으로 반환한다. `month`가 null이면 한국 시간 이번 달이다.
- `RecurringIncomeRepository.findAllActiveByFamilyUuid(familyUuid)`, `RecurringIncomeRunRepository.findProcessedUuids(Collection<CustomUuid> uuids, YearMonth month)`를 JPA 저장소·구현과 함께 더한다. 빈 목록이면 쿼리 없이 빈 집합을 돌려준다(MySQL `IN ()` 오류 방지).

### 3. 컨트롤러와 요청 DTO

- `recurring/presentation/controller/RecurringIncomeController.java`(신규): `/api/v1/families/{familyUuid}/recurring-incomes`에 POST·GET(`month` 선택, `YYYY-MM`이 아니면 400 `INVALID_INPUT_VALUE`), `/{uuid}`에 PUT·DELETE.
- `presentation/dto/CreateRecurringIncomeRequest.java`(name 필수 1~100자, amount 필수 양수·`@Digits(integer=10, fraction=2)`, categoryUuid 필수, schedule 필수), `UpdateRecurringIncomeRequest.java`(모두 선택), `RecurringIncomeScheduleRequest.java`(kind 필수, dayOfMonth), `RecurringIncomeResponse.java`(`schedule` 객체 포함), `GetRecurringIncomesResponse.java`(`items`).

### 4. API 통합 테스트

`RecurringIncomeControllerTest`(신규, `AbstractControllerTest`)에서 확인한다.

- 등록 201과 응답 필드(`schedule.kind=LAST_DAY`, `dayOfMonth=null`), 31일 등록, `DAY_OF_MONTH`에 32·0·누락, `LAST_DAY`에 일자 동반은 400.
- 지출 카테고리·다른 가족 카테고리 거절, 다른 가족 구성원과 탈퇴 구성원의 목록·수정·종료 거절, 같은 가족의 다른 활성 구성원이 수정·종료 성공.
- 목록 `month=2026-04`에 처리 행이 있는 설정만 `processedForMonth=true`, 잘못된 `month`는 400, 종료한 설정은 목록에서 빠짐.
- 금액만 PUT하면 적용 시작일 유지(저장소로 확인).

### 5. 연동 토큰 거절 회귀와 API 문서

`ApiTokenAccessPolicyTest`에 연동 토큰으로 `/recurring-incomes` GET·PUT이 허용되지 않음을 단언하는 사례를 더한다. 기존 반복 지출 허용 사례는 그대로 통과해야 한다. `backend/docs/data-schema.md`의 API 목록에 수입 설정 경로 네 개를 더한다.

## 검증

```bash
# cwd: <repo root>
cd backend && ./gradlew test --tests "*RecurringIncomeControllerTest" --tests "*RecurringIncomeStorageIntegrationTest" --tests "*ApiTokenAccessPolicyTest"
cd backend && ./gradlew qualityCheck test
python3 scripts/check-adr-links.py
```

## 변경 파일

| 파일 | 변경 |
| --- | --- |
| `backend/src/main/java/com/bifos/accountbook/recurring/domain/value/RecurringIncomeScheduleKind.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/recurring/domain/value/RecurringIncomeSchedule.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/recurring/application/dto/RecurringIncomeInfo.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/recurring/application/service/RecurringIncomeService.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/recurring/domain/repository/RecurringIncomeRepository.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/recurring/domain/repository/RecurringIncomeRunRepository.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/recurring/infra/repository/jpa/RecurringIncomeJpaRepository.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/recurring/infra/repository/jpa/RecurringIncomeRunJpaRepository.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/recurring/infra/repository/impl/RecurringIncomeRepositoryImpl.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/recurring/infra/repository/impl/RecurringIncomeRunRepositoryImpl.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/recurring/presentation/controller/RecurringIncomeController.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/recurring/presentation/dto/CreateRecurringIncomeRequest.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/recurring/presentation/dto/UpdateRecurringIncomeRequest.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/recurring/presentation/dto/RecurringIncomeScheduleRequest.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/recurring/presentation/dto/RecurringIncomeResponse.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/recurring/presentation/dto/GetRecurringIncomesResponse.java` | 신규 |
| `backend/src/test/java/com/bifos/accountbook/recurring/presentation/controller/RecurringIncomeControllerTest.java` | 신규 |
| `backend/src/test/java/com/bifos/accountbook/recurring/application/service/RecurringIncomeStorageIntegrationTest.java` | 수정 |
| `backend/src/test/java/com/bifos/accountbook/config/security/ApiTokenAccessPolicyTest.java` | 수정 |
| `backend/docs/data-schema.md` | 수정 |
