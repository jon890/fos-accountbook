# 저장 형식

백엔드의 테이블과 요청, 응답 형식을 정의한 코드로 가는 목차다.

테이블의 정본은 마이그레이션이고, 필드의 뜻은 엔티티와 DTO 의 주석에 있다. API 의 정본은 컨트롤러와 거기서 만드는 OpenAPI 문서다.

프론트엔드의 [저장 형식 문서](../../frontend/docs/data-schema.md) 는 받은 응답을 검증하는 코드로 가는 목차다. 요청이나 응답의 필드를 바꾸면 그 코드도 같은 PR 에서 고친다.

## 관리 원칙

### 테이블과 마이그레이션

- 스키마는 [마이그레이션](../src/main/resources/db/migration) 으로만 바꾼다. 이미 적용한 파일은 주석도 고치지 않는다.
- 새 파일의 버전은 타임스탬프로 짓는다.
- 예약어일 수 있는 이름은 마이그레이션과 엔티티의 `@Column` 양쪽에서 백틱으로 감싼다. 테스트가 쓰는 H2 의 MySQL 모드는 MySQL 예약어를 걸러 내지 못한다. `year_month` 는 배포할 때에야 오류가 났고, 마이그레이션만 고친 뒤에는 JPA 가 만든 INSERT 에서 다시 났다.
- 테스트는 엔티티로 스키마를 만들어 마이그레이션을 실행하지 않는다. 칸을 바꾸면 [MySQL 확인 스크립트](../scripts/check-migrations-mysql.sh) 로 둘이 맞는지 본다.
- 새 테이블은 `utf8mb4_unicode_ci` 로 만든다. UUID 칸끼리 비교하려면 두 테이블의 collation 이 같아야 한다.

### 값

- 내부 키는 숫자이고 밖에는 UUID 만 보인다([ADR-B02](adr/ADR-B02-uuid-dual-key.md)).
- 지울 때는 행을 남기고 상태를 바꾼다([ADR-B03](adr/ADR-B03-soft-delete-strategy.md)). 초대, 예산 항목의 카테고리 묶음, 월 목표의 항목은 행을 실제로 지운다.
- 거래와 반복 설정은 카테고리를, 지출은 결제수단을 UUID 로만 가리킨다. 소속과 종류는 서비스가 확인한다([ADR-B05](adr/ADR-B05-category-cache-strategy.md)).
- 금액은 `BigDecimal` 로 다룬다([ADR-B07](adr/ADR-B07-bigdecimal-money-handling.md)).
- 만든 시각과 고친 시각은 JPA Auditing 이 서버의 기본 시간대로 채운다. 「오늘」 과 「이번 달」 은 한국 날짜로 따로 구한다([ADR-B21](adr/ADR-B21-business-date-asia-seoul.md)).

지출을 고치거나 지우거나 다른 카테고리로 옮기면 그 전 값이 따로 남는다. 지출 합계는 결제 금액에서 환급액을 뺀 실부담액을 더하고, 실부담액은 저장하지 않는다.

이력을 빠짐없이 남기기 시작한 시각을 운영에서 기록하는 방법은 [보장 시각 엔티티의 주석](../src/main/java/com/bifos/accountbook/expense/domain/entity/ExpenseHistoryGuarantee.java) 에 있다.

## 저장 형식 목차

### 테이블

| 담는 것 | 정의 |
| --- | --- |
| 전체 테이블, 색인, 제약 | [마이그레이션](../src/main/resources/db/migration) |
| 사용자, 설정과 기본 가족 | [User](../src/main/java/com/bifos/accountbook/user/domain/entity/User.java), [UserProfile](../src/main/java/com/bifos/accountbook/user/domain/entity/UserProfile.java) |
| 가족과 월 예산, 구성원과 역할 | [Family](../src/main/java/com/bifos/accountbook/family/domain/entity/Family.java), [FamilyMember](../src/main/java/com/bifos/accountbook/family/domain/entity/FamilyMember.java) |
| 초대 | [Invitation](../src/main/java/com/bifos/accountbook/invitation/domain/entity/Invitation.java) |
| 카테고리 | [Category](../src/main/java/com/bifos/accountbook/category/domain/entity/Category.java) |
| 결제수단 | [PaymentMethod](../src/main/java/com/bifos/accountbook/paymentmethod/domain/entity/PaymentMethod.java) |
| 지출과 수입 | [Expense](../src/main/java/com/bifos/accountbook/expense/domain/entity/Expense.java), [Income](../src/main/java/com/bifos/accountbook/income/domain/entity/Income.java) |
| 지출을 고치기 전 값과 이력 보장 시각 | [ExpenseRevision](../src/main/java/com/bifos/accountbook/expense/domain/entity/ExpenseRevision.java), [ExpenseHistoryGuarantee](../src/main/java/com/bifos/accountbook/expense/domain/entity/ExpenseHistoryGuarantee.java) |
| 반복 지출 설정과 일정 | [RecurringExpense](../src/main/java/com/bifos/accountbook/recurring/domain/entity/RecurringExpense.java), [RecurringExpenseSchedule](../src/main/java/com/bifos/accountbook/recurring/domain/value/RecurringExpenseSchedule.java) |
| 반복 수입 설정과 월별 처리 이력 | [RecurringIncome](../src/main/java/com/bifos/accountbook/recurring/domain/entity/RecurringIncome.java), [RecurringIncomeRun](../src/main/java/com/bifos/accountbook/recurring/domain/entity/RecurringIncomeRun.java) |
| 예산 항목과 카테고리 묶음 | [BudgetItem](../src/main/java/com/bifos/accountbook/budgetitem/domain/entity/BudgetItem.java), [BudgetItemCategory](../src/main/java/com/bifos/accountbook/budgetitem/domain/entity/BudgetItemCategory.java) |
| 월 목표와 카테고리별 금액 | [MonthlyGoal](../src/main/java/com/bifos/accountbook/monthlygoal/domain/entity/MonthlyGoal.java), [MonthlyGoalItem](../src/main/java/com/bifos/accountbook/monthlygoal/domain/entity/MonthlyGoalItem.java) |
| 할부 | [Installment](../src/main/java/com/bifos/accountbook/installment/domain/entity/Installment.java) |
| 가져온 카드 거래와 처리를 마친 취소 | [CardTransaction](../src/main/java/com/bifos/accountbook/cardimport/domain/entity/CardTransaction.java), [CardCancellation](../src/main/java/com/bifos/accountbook/cardimport/domain/entity/CardCancellation.java) |
| 알림과 알림 종류 | [Notification](../src/main/java/com/bifos/accountbook/notification/domain/entity/Notification.java), [NotificationType](../src/main/java/com/bifos/accountbook/notification/domain/value/NotificationType.java) |
| 연동 토큰 | [ApiToken](../src/main/java/com/bifos/accountbook/apitoken/domain/entity/ApiToken.java) |

### 요청과 응답

경로는 모두 `/api/v1` 로 시작한다.

| 담는 것 | 정의 |
| --- | --- |
| 공통 응답 틀과 쪽 나누기 | [공통 DTO](../src/main/java/com/bifos/accountbook/shared/dto) |
| 오류 코드와 HTTP 상태 | [ErrorCode](../src/main/java/com/bifos/accountbook/shared/exception/ErrorCode.java) |
| 로그인, 토큰 갱신, 프로필 | [컨트롤러](../src/main/java/com/bifos/accountbook/user/presentation/controller), [DTO](../src/main/java/com/bifos/accountbook/user/application/dto), [토큰 갱신 요청](../src/main/java/com/bifos/accountbook/user/presentation/dto) |
| 가족과 구성원 | [컨트롤러](../src/main/java/com/bifos/accountbook/family/presentation/controller), [DTO](../src/main/java/com/bifos/accountbook/family/application/dto) |
| 초대 | [컨트롤러](../src/main/java/com/bifos/accountbook/invitation/presentation/controller), [DTO](../src/main/java/com/bifos/accountbook/invitation/application/dto) |
| 카테고리 | [컨트롤러](../src/main/java/com/bifos/accountbook/category/presentation/controller), [DTO](../src/main/java/com/bifos/accountbook/category/application/dto) |
| 결제수단 | [컨트롤러](../src/main/java/com/bifos/accountbook/paymentmethod/presentation/controller), [DTO](../src/main/java/com/bifos/accountbook/paymentmethod/application/dto) |
| 지출 | [컨트롤러](../src/main/java/com/bifos/accountbook/expense/presentation/controller), [DTO](../src/main/java/com/bifos/accountbook/expense/application/dto) |
| 수입 | [컨트롤러](../src/main/java/com/bifos/accountbook/income/presentation/controller), [DTO](../src/main/java/com/bifos/accountbook/income/application/dto) |
| 반복 지출과 반복 수입 | [컨트롤러](../src/main/java/com/bifos/accountbook/recurring/presentation/controller), [요청과 응답 DTO](../src/main/java/com/bifos/accountbook/recurring/presentation/dto), [서비스 DTO](../src/main/java/com/bifos/accountbook/recurring/application/dto) |
| 예산 항목 | [컨트롤러](../src/main/java/com/bifos/accountbook/budgetitem/presentation/controller), [DTO](../src/main/java/com/bifos/accountbook/budgetitem/application/dto) |
| 월 목표와 진행 | [컨트롤러](../src/main/java/com/bifos/accountbook/monthlygoal/presentation/controller), [DTO](../src/main/java/com/bifos/accountbook/monthlygoal/application/dto) |
| 할부 | [컨트롤러](../src/main/java/com/bifos/accountbook/installment/presentation/controller), [DTO](../src/main/java/com/bifos/accountbook/installment/application/dto) |
| 카드 거래 가져오기 | [컨트롤러](../src/main/java/com/bifos/accountbook/cardimport/presentation/controller), [DTO](../src/main/java/com/bifos/accountbook/cardimport/application/dto) |
| 통계와 예산 요약 | [컨트롤러](../src/main/java/com/bifos/accountbook/dashboard/presentation/controller), [DTO](../src/main/java/com/bifos/accountbook/dashboard/application/dto) |
| 알림 | [컨트롤러](../src/main/java/com/bifos/accountbook/notification/presentation/controller), [DTO](../src/main/java/com/bifos/accountbook/notification/application/dto) |
| 연동 토큰 | [컨트롤러](../src/main/java/com/bifos/accountbook/apitoken/presentation/controller), [DTO](../src/main/java/com/bifos/accountbook/apitoken/application/dto) |

<!-- 문서 양식: data-schema -->
