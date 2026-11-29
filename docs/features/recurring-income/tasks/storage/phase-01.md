# Phase 01. 반복 수입 설정 저장 준비

**Execution profile**: deep

## 목표

반복 수입의 저장 구조와 정합성 규칙을 로컬 MySQL과 서비스 계층에서 검증한다.

**범위 외**: API, 웹, 자동 실행, 알림, MCP.

## 컨텍스트

**요구사항**: REQ1, REQ5, REQ7, REQ10, REQ11, REQ12

**근거 문서**: `docs/features/recurring-income/spec.md`, `docs/features/recurring-income/design.md`

## 의도 메모

- 사용자 결정에 따라 이번 PR은 저장 동작까지 준비한다. 요구사항의 사용자 인수는 기능을 공개할 다음 PR에서 완료한다.
- 기존 반복 지출의 상태와 저장 경로는 유지한다.

## 작업 항목

### 1. 설정과 월 처리 이력 저장

`RecurringExpense`의 저장 관례를 따라 수입 설정을 별도 테이블에 만든다. 수입 금액은 `Income`과 같은 정밀도를 쓰고, 월별 이력은 거래와 독립적으로 보존한다. 설정과 연월의 유일 키를 둔다.

### 2. 가족 잠금과 설정 변경

`FamilyJpaRepository`의 활성 가족 조회에 쓰기 잠금 경로를 추가한다. 설정 등록·수정·종료, 카테고리 삭제와 가족 삭제가 같은 가족 행을 먼저 잠근다. 설정 변경은 활성 가족 구성원을 확인한 뒤 가족과 설정 UUID를 함께 사용한다. 등록일 또는 일정 변경일의 다음 한국 업무 날짜부터 적용한다.

### 3. 수입 카테고리 이관

`CategoryService`는 활성 카테고리를 DB에서 검증한다. 수입 카테고리 삭제 시 기존 수입 거래 이관에 이어 설정도 기본 수입 카테고리로 옮기고, 커밋 후 가족의 목록 캐시를 비운다. 저장 구조의 설명은 백엔드 스키마 문서에 추가한다.

### 4. 설정·이력 저장과 카테고리 이관 확인

`RecurringIncomeStorageIntegrationTest`에서 가족과 카테고리 접근 거절, 일정 변경, 월별 유일 키, 잠금 경쟁 및 카테고리 이관을 확인한다. MySQL 스키마 검증은 이전 Flyway 이력에 새 마이그레이션을 적용하고 앱을 기동한다.

## 검증

```bash
cd backend && ./gradlew qualityCheck test
backend/scripts/check-migrations-mysql.sh
python3 scripts/check-adr-links.py
```

## 변경 파일

| 파일 | 변경 |
| --- | --- |
| `backend/src/main/java/com/bifos/accountbook/recurring/domain/entity/RecurringIncome.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/recurring/domain/entity/RecurringIncomeRun.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/recurring/domain/value/RecurringIncomeSchedule.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/recurring/domain/value/RecurringIncomeStatus.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/recurring/domain/converter/RecurringIncomeStatusConverter.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/recurring/domain/repository/RecurringIncomeRepository.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/recurring/domain/repository/RecurringIncomeRunRepository.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/recurring/infra/repository/jpa/RecurringIncomeJpaRepository.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/recurring/infra/repository/jpa/RecurringIncomeRunJpaRepository.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/recurring/infra/repository/impl/RecurringIncomeRepositoryImpl.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/recurring/infra/repository/impl/RecurringIncomeRunRepositoryImpl.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/recurring/application/service/RecurringIncomeService.java` | 신규 |
| `backend/src/main/java/com/bifos/accountbook/family/domain/repository/FamilyRepository.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/family/infra/repository/jpa/FamilyJpaRepository.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/family/infra/repository/impl/FamilyRepositoryImpl.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/family/application/service/FamilyService.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/category/application/service/CategoryService.java` | 수정 |
| `backend/src/main/java/com/bifos/accountbook/shared/exception/ErrorCode.java` | 수정 |
| `backend/src/main/resources/db/migration/V20261130_1200__create_recurring_incomes.sql` | 신규 |
| `backend/src/test/java/com/bifos/accountbook/recurring/application/service/RecurringIncomeStorageIntegrationTest.java` | 신규 |
| `backend/docs/data-schema.md` | 수정 |
