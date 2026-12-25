# 저장 형식

프론트엔드는 데이터를 저장하지 않는다. 이 문서는 백엔드와 주고받는 데이터의 형식을 정의한 코드로 가는 목차다.

테이블의 정본은 [백엔드 마이그레이션](../../backend/src/main/resources/db/migration) 이고, API 의 정본은 백엔드 컨트롤러와 거기서 만드는 OpenAPI 문서다. [백엔드의 저장 형식 문서](../../backend/docs/data-schema.md) 는 그 정본으로 가는 목차다.

필드의 뜻은 아래에 링크한 코드의 주석에 있다.

## 관리 원칙

- 백엔드가 요청이나 응답의 필드를 바꾸면 타입과 응답 스키마를 같은 PR 에서 고친다. 새 백엔드 경로를 부르면 응답 스키마도 만든다.
- 서비스가 받는 응답은 Zod 로 검증한다. 모르는 필드는 버리고, 빠졌거나 타입이 다른 필드는 오류로 본다([ADR-F42](adr/ADR-F42-service-response-validation.md)).
- 사용자 입력도 Server Action 에서 Zod 로 검증한다([ADR-F06](adr/ADR-F06-zod-runtime-validation.md)).
- 금액은 JSON 숫자로 받는다. 문자열로 바꾸지 않는다.
- 백엔드 주소는 환경 변수 `BACKEND_API_URL` 이 정하고 `/api/v1` 까지 포함한다. 이전과 호환되지 않게 바꿀 때는 `/api/v2` 를 새로 연다([ADR-B11](../../backend/docs/adr/ADR-B11-api-versioning-strategy.md)).

## 저장 형식 목차

| 담는 것 | 정의 |
| --- | --- |
| 응답의 공통 틀, 쪽 나누기, 오류 | [공통 타입](../src/types/common.ts), [공통 응답 스키마](../src/lib/schemas/responses/common.ts) |
| 로그인 응답, 사용자, 프로필 | [인증 타입](../src/types/auth/index.ts), [사용자 응답 스키마](../src/lib/schemas/responses/user.ts) |
| 로그인 세션과 토큰 | [세션 타입](../src/types/next-auth.d.ts) |
| 고른 가족 쿠키 | [쿠키 코드](../src/lib/server/auth/selected-family-cookie.ts) |
| 가족과 구성원 | [가족 타입](../src/types/family.ts), [가족 응답 스키마](../src/lib/schemas/responses/family.ts) |
| 초대 | [초대 타입](../src/types/invitation.ts), [초대 응답 스키마](../src/lib/schemas/responses/invitation.ts) |
| 카테고리 | [카테고리 타입](../src/types/category.ts), [입력 스키마](../src/lib/schemas/category.ts), [응답 스키마](../src/lib/schemas/responses/category.ts) |
| 결제수단 | [결제수단 타입](../src/types/payment-method.ts), [입력 스키마](../src/lib/schemas/payment-method.ts), [응답 스키마](../src/lib/schemas/responses/payment-method.ts) |
| 지출과 수입 | [지출 타입](../src/types/expense.ts), [수입 타입](../src/types/income.ts), [거래 응답 스키마](../src/lib/schemas/responses/transaction.ts) |
| 달력 홈의 한 달 | [달력 타입](../src/types/calendar.ts), [달력 응답 스키마](../src/lib/schemas/responses/calendar.ts) |
| 월 통계, 카테고리 분포, 월별 추이 | [통계 타입](../src/types/dashboard.ts), [분석 타입](../src/types/analytics.ts), [통계 응답 스키마](../src/lib/schemas/responses/dashboard.ts) |
| 예산 항목과 예산 요약 | [예산 항목 타입](../src/types/budget-item.ts), [입력 스키마](../src/lib/schemas/budget-item.ts), [응답 스키마](../src/lib/schemas/responses/budget-item.ts) |
| 정기 지출 | [정기 지출 타입](../src/types/recurring-expense.ts), [입력 스키마](../src/lib/schemas/recurring-expense.ts), [응답 스키마](../src/lib/schemas/responses/recurring-expense.ts) |
| 정기 수입 | [정기 수입 타입](../src/types/recurring-income.ts), [입력 스키마](../src/lib/schemas/recurring-income.ts), [응답 스키마](../src/lib/schemas/responses/recurring-income.ts) |
| 할부 | [할부 타입](../src/types/installment.ts), [입력 스키마](../src/lib/schemas/installment.ts), [응답 스키마](../src/lib/schemas/responses/installment.ts) |
| 알림 | [알림 타입](../src/types/actions/notification.ts), [알림 응답 스키마](../src/lib/schemas/responses/notification.ts) |
| 외부 연동 토큰 | [토큰 타입](../src/types/api-token.ts), [사용자 응답 스키마](../src/lib/schemas/responses/user.ts) |
| 환경 변수 | [서버 환경 변수 스키마](../src/lib/env/schemas/server.env.schema.ts) |

<!-- 문서 양식: data-schema -->
