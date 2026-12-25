# ADR 목록 (백엔드)

백엔드 결정은 여기, 프론트엔드는 `frontend/docs/adr/INDEX.md`, 저장소 전체는 `docs/adr/INDEX.md` 가 소유한다.
새 결정은 파일 하나를 만들고 아래 표에 한 줄을 더한다([기록을 두는 방법](../../../docs/adr/INDEX.md#기록을-두는-방법)).

| 번호 | 결정 | 상태 |
| --- | --- | --- |
| [ADR-B01](ADR-B01-java-spring-mysql.md) | Java 21 + Spring Boot + MySQL 8.4 LTS | accepted |
| [ADR-B02](ADR-B02-uuid-dual-key.md) | UUID 이중 키 전략 | accepted |
| [ADR-B03](ADR-B03-soft-delete-strategy.md) | Soft Delete 전략 | accepted |
| [ADR-B04](ADR-B04-jwt-authentication.md) | JWT 인증 | accepted |
| [ADR-B05](ADR-B05-category-cache-strategy.md) | Category 캐시 전략 | accepted |
| [ADR-B06](ADR-B06-caffeine-local-cache.md) | Caffeine 로컬 캐시 | accepted |
| [ADR-B07](ADR-B07-bigdecimal-money-handling.md) | BigDecimal 금액 처리 | accepted |
| [ADR-B08](ADR-B08-event-budget-notifications.md) | 이벤트 기반 예산 알림 | accepted |
| [ADR-B10](ADR-B10-querydsl-dynamic-queries.md) | QueryDSL 동적 쿼리 | accepted |
| [ADR-B11](ADR-B11-api-versioning-strategy.md) | API 버전 관리 전략 | accepted |
| [ADR-B12](ADR-B12-recurring-expense-scheduler.md) | 반복 지출 스케줄러 | accepted |
| [ADR-B14](ADR-B14-ci-code-review.md) | CI 코드 리뷰 워크플로 ([ADR-M05](../../../docs/adr/ADR-M05-claude-pr-review.md)로 대체) | superseded |
| [ADR-B16](ADR-B16-domain-package-structure.md) | 도메인 기반 패키지 리팩토링 | accepted |
| [ADR-B17](ADR-B17-social-login-signature.md) | 소셜 로그인 서명 | accepted |
| [ADR-B18](ADR-B18-agent-integration-token.md) | 외부 에이전트 연동 토큰 | accepted |
| [ADR-B19](ADR-B19-jwt-token-type-claim.md) | access token 과 refresh token 을 typ 클레임으로 구분한다 | accepted |
| [ADR-B21](ADR-B21-business-date-asia-seoul.md) | 업무 날짜 판정은 Asia/Seoul로 하고 기본 Clock은 유지한다 | accepted |
| [ADR-B22](ADR-B22-static-analysis-tools.md) | 코드 규칙은 도구 설정이 갖고 기존 위반은 기준 파일에 얼린다 | accepted |
| [ADR-B24](ADR-B24-family-without-transaction-collections.md) | Family 는 지출과 수입 컬렉션을 갖지 않는다 | accepted |
| [ADR-B28](ADR-B28-recurring-income-processing.md) | 반복 수입은 설정과 월별 성공 이력을 따로 저장한다 | accepted |
| [ADR-B29](ADR-B29-recurring-income-notification.md) | 반복 수입과 일별 앱 알림을 한 트랜잭션에서 저장한다 | accepted |
| [ADR-B30](ADR-B30-monthly-goals.md) | 월 목표는 예산과 따로 가족과 달 단위로 저장하고 달 버전으로 덮어쓰기를 막는다 | accepted |
| [ADR-B31](ADR-B31-expense-revisions.md) | 지출의 고치기 전 값을 남겨 시각 당시 예산 합계를 낸다 | accepted |
| [ADR-B32](ADR-B32-card-transaction-number.md) | 카드 거래 번호를 지출과 따로 저장해 같은 거래를 한 번만 넣는다 | accepted |

## 지운 기록

여기에는 기술이나 구조를 고른 기록만 둔다. 동작, 권한, 코드 작성 규칙만 적은 기록은 2026-12-25 에 지우고, 지금도 필요한 규칙과 이유를 아래 자리로 옮겼다.

지운 본문은 [커밋 3bee08c8](https://github.com/jon890/fos-accountbook/tree/3bee08c8f6ff33b36e34445e494f2108d06ccb86/backend/docs/adr) 에서 볼 수 있다. B08, B16, B18 에서 덜어 낸 규칙도 같은 커밋에 있다. 지운 번호는 다시 쓰지 않는다.

| 지운 번호 | 결정 | 옮긴 자리 |
| --- | --- | --- |
| B09 | FamilyMember 역할 기반 권한 | [가족 권한](../flow.md#가족-권한), [제품 범위](../prd.md#범위) |
| B13 | 반복 지출 수정은 설정 전체에 반영 | [반복 지출의 설정](../features/recurring-expense/design.md#설정) |
| B15 | Flyway SQL 백틱 컨벤션 | [테이블 관리 원칙](../data-schema.md#테이블과-마이그레이션) |
| B20 | 운영 로그에 요청과 응답 본문을 남기지 않는다 | [로그](../flow.md#로그) |
| B23 | 카테고리를 지출용과 수입용으로 나눈다 | [카테고리](../features/category/design.md), [카테고리를 지울 때](../flow.md#카테고리를-지울-때) |
| B25 | 예산 항목으로 카테고리 묶음별 한도를 둔다 | [예산](../features/budget/design.md) |
| B26 | 월 예산은 전체 예산이고 생활비 한도는 나머지다 | [예산](../features/budget/design.md) |
| B27 | 할부는 지출과 따로 저장하고 예산과 집계에 넣지 않는다 | [할부](../features/installments/design.md) |
