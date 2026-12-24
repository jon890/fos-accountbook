# CLAUDE.md — fos-accountbook-backend

Claude Code가 항상 따라야 할 규칙과 참조 문서 포인터.

## 컨텍스트 문서

> **원칙**: 기술적 의사결정과 전략적 가이드라인은 `docs/`가 source of truth. CLAUDE.md와 docs 내용이 다르면 **docs가 우선**.

| 문서 | 역할 | 언제 읽을까 |
|---|---|---|
| [`docs/prd.md`](docs/prd.md) | 제품의 목적과 대상, 사용자 시나리오, 범위와 성공 기준 | 새 기능 추가 전 |
| [`docs/flow.md`](docs/flow.md) | 여러 도메인이 함께 지나는 흐름, 기능 설계 문서의 목차, 가족 행 잠금 | 도메인 간 흐름 변경 시 |
| [`docs/adr/INDEX.md`](docs/adr/INDEX.md) | 기술 의사결정 기록 (ADR-B, 목록은 INDEX) | 기술 결정 시, 아키텍처 질문 시 |
| [`docs/code-architecture.md`](docs/code-architecture.md) | 폴더 배치, 새 파일을 둘 자리, 의존 방향, 이름 규칙 | 새 도메인 추가, 레이어 경계 검토 |
| [`docs/data-schema.md`](docs/data-schema.md) | 테이블과 API 를 정의한 코드로 가는 목차, 저장 형식 관리 원칙 | 스키마 변경, API 응답 설계 |
| [`docs/glossary.md`](docs/glossary.md) | 예산 합계, 생활비처럼 뜻을 따로 정한 말 | 집계 규칙을 읽거나 바꿀 때 |
| `docs/features/<기능>/design.md` | 기능 하나의 규칙과 흐름 (목차는 `flow.md` 의 「상세 설계」) | 그 기능을 바꿀 때 |
| [`docs/testing-strategy.md`](docs/testing-strategy.md) | 테스트 피라미드, OpenAPI 계약 검증, Spring Profiles | 테스트 추가/삭제 |

### 상황별 ADR 필수 참조

아래 작업을 할 때는 해당 ADR을 반드시 먼저 읽는다 — 라이브러리 고유 함정·실험 결과·정책 근거가 담겨 있어 모르고 진행하면 버그 재발 위험.

| 상황 | 필수 확인 ADR |
|---|---|
| UUID 식별자 설계 (신규 테이블) | [ADR-B02](docs/adr/ADR-B02-uuid-dual-key.md) — UUID 이중 키 전략 (`id BIGINT` + `uuid VARCHAR(36)`) |
| Soft Delete 적용 | [ADR-B03](docs/adr/ADR-B03-soft-delete-strategy.md) — `status` Enum 기반 (`ACTIVE`/`DELETED`) |
| JWT/인증 관련 변경 | [ADR-B04](docs/adr/ADR-B04-jwt-authentication.md) — HS512, access 15분/refresh 7일 |
| `@CacheEvict`/`@Cacheable`, Caffeine 조정 | [ADR-B05](docs/adr/ADR-B05-category-cache-strategy.md), [ADR-B06](docs/adr/ADR-B06-caffeine-local-cache.md) — Category 캐시 전략, Caffeine 로컬 캐시 |
| 금액(Money) 계산 | [ADR-B07](docs/adr/ADR-B07-bigdecimal-money-handling.md) — BigDecimal 금액 처리 (double/float 금지) |
| Application Event 발행 (AFTER_COMMIT 등) | [ADR-B08](docs/adr/ADR-B08-event-budget-notifications.md) — 이벤트 기반 예산 알림 (알림 실패가 본 작업 막지 않도록 예외 삼킴) |
| Family/FamilyMember 권한 검사 | [ADR-B09](docs/adr/ADR-B09-family-member-roles.md) — 역할 기반 권한 (`@ValidateFamilyAccess` AOP) |
| QueryDSL 동적 쿼리 추가 | [ADR-B10](docs/adr/ADR-B10-querydsl-dynamic-queries.md) — 동적 쿼리 패턴 |
| 새 엔드포인트 경로 설계 | [ADR-B11](docs/adr/ADR-B11-api-versioning-strategy.md) — API 버전 관리 전략 |
| 반복 지출 스케줄/수정 | [ADR-B12](docs/adr/ADR-B12-recurring-expense-scheduler.md), [ADR-B13](docs/adr/ADR-B13-recurring-expense-update.md) — `@Scheduled`, 놓친 날 보충, 수정의 적용 시점 |
| Flyway 마이그레이션 작성 | [ADR-B15](docs/adr/ADR-B15-flyway-backtick-convention.md) — SQL 백틱 컨벤션 (예약어 이스케이프) |
| 패키지/도메인 구조 변경 | [ADR-B16](docs/adr/ADR-B16-domain-package-structure.md) — 도메인 기반 패키지 리팩토링 |
| 소셜 로그인 서명 검증 | [ADR-B17](docs/adr/ADR-B17-social-login-signature.md) — 프론트엔드 서버 서명 필수 |
| 외부 에이전트 연동 토큰 | [ADR-B18](docs/adr/ADR-B18-agent-integration-token.md) — 사용자별 토큰과 허용 경로 |
| JWT 발급과 검증 | [ADR-B19](docs/adr/ADR-B19-jwt-token-type-claim.md) — access 와 refresh 를 `typ` 클레임으로 구분, `typ` 없는 토큰 거부 |
| 요청 응답 로깅, 예외 로그 | [ADR-B20](docs/adr/ADR-B20-log-body-policy.md) — INFO 에 본문을 남기지 않고 인증 경로 본문은 DEBUG 에서도 생략 |
| 업무 날짜, Clock 또는 스케줄러 시간대 변경 | [ADR-B21](docs/adr/ADR-B21-business-date-asia-seoul.md) — 업무 날짜는 Asia/Seoul, 기본 Clock과 감사 시각은 JVM 기준 유지 |
| 백엔드 포맷, 구조·코드 모양 검사 | [ADR-B22](docs/adr/ADR-B22-static-analysis-tools.md) — Spotless, ArchUnit, Checkstyle 로 검사하고 기존 구조 위반은 기준 파일에서 관리 |
| 가족 엔티티의 거래 연관관계, 수입·지출 등록 및 가족 삭제 | [ADR-B24](docs/adr/ADR-B24-family-without-transaction-collections.md) — 가족은 거래 컬렉션을 갖지 않으며 수입·지출 저장소가 거래를 저장하고 정리한다 |
| 예산 항목의 카테고리 배정, 항목별·생활비 지출 집계 | [ADR-B25](docs/adr/ADR-B25-budget-items.md) — 지출 카테고리는 한 항목에만 속하며 생활비는 예산 대상 지출에서 항목 지출을 빼서 계산한다 |
| 월 예산, 생활비 한도, 월 통계·예산 알림 집계 | [ADR-B26](docs/adr/ADR-B26-monthly-budget-is-total.md) — 월 예산은 전체 한도이며 생활비 한도는 항목 한도를 뺀 나머지다 |
| 할부 등록, 회차 진행률·회차별 금액 계산 | [ADR-B27](docs/adr/ADR-B27-installments-outside-budget.md) — 할부는 지출과 예산 집계에 포함하지 않고 회차와 금액을 조회 시 계산한다 |
| 반복 수입 설정 저장, 스케줄 실행·재시도 | [ADR-B28](docs/adr/ADR-B28-recurring-income-processing.md) — 설정과 월별 성공 이력을 분리하고 수입 거래를 삭제해도 이력은 남긴다 |
| 반복 수입 자동 등록과 일별 앱 알림 저장 | [ADR-B29](docs/adr/ADR-B29-recurring-income-notification.md) — 수입 거래, 월별 성공 이력, 한국 날짜 기준 일별 알림을 한 트랜잭션에 저장한다 |
| 카드 거래 가져오기, 거래 번호의 형식 | [ADR-B32](docs/adr/ADR-B32-card-transaction-number.md) — 거래 번호를 지출과 따로 저장한다. 저장된 번호를 알아보지 못하게 되므로 형식을 바꾸지 않는다 |

---

## Commands

```bash
# 빌드 (테스트·체크스타일 제외)
./gradlew build -x test -x checkstyleMain -x checkstyleTest --no-daemon

# 전체 테스트
./gradlew test --no-daemon

# 단일 테스트 클래스
./gradlew test --tests "*NotificationControllerTest*" --no-daemon

# 코드 스타일 검사
./gradlew checkstyleMain checkstyleTest --no-daemon

# 포맷 적용
./gradlew spotlessApply --no-daemon

# ArchUnit 구조 규칙만 검사
./gradlew archTest --no-daemon

# 포맷, Checkstyle, ArchUnit 검사
./gradlew qualityCheck --no-daemon

# 통합 검증
./gradlew qualityCheck test build --no-daemon

# 로컬 MySQL 실행 (Docker)
docker compose -f docker/compose.yml up -d

# 앱 실행 (local 프로파일)
./gradlew bootRun --args='--spring.profiles.active=local'
```

**비대화형 함정**: `--no-daemon` 필수. 데몬 잔존 시 테스트가 상호 간섭. `--console=plain` 으로 ANSI 색상 제거 권장 (sub-agent 로그 파싱 편의).

---

## Architecture

도메인 기반 패키지 구조 ([ADR-B16](docs/adr/ADR-B16-domain-package-structure.md)). 패키지 경로: `com.bifos.accountbook`.

레이어 방향과 Controller 의 Repository 직접 의존은 ArchUnit 이 막는다(아래 「코드 스타일」 표).

도메인 목록과 레이어 책임은 [`docs/code-architecture.md`](docs/code-architecture.md) 의 「디렉터리 배치」 가 소유한다.

---

## Key Patterns

### 인증과 소유권 검증

컨트롤러는 `@LoginUser LoginUserDto` 로 로그인 사용자를 받는다.
서비스 메서드에 `@ValidateFamilyAccess` 를 붙이고 인자에 `@UserUuid`, `@FamilyUuid` 를 붙이면 AOP 가 가족 구성원인지 확인한다.

거래나 반복 설정을 등록하고 고치는 메서드에는 `@ValidateFamilyAccess` 를 쓰지 않는다. 트랜잭션의 첫 조회로 가족 행을 잠근 뒤 `FamilyValidationService` 를 직접 부른다. 까닭은 `CategoryService.validateAndFindAfterFamilyLock` 의 주석에 있다.

Deprecated legacy 경로(Category, Notification 컨트롤러)와 `/users/me/api-tokens` 는 가족 리소스 URL 에 `familyUuid` 를 넣는 규칙의 예외다.

### CustomUuid

모든 도메인 식별자는 `CustomUuid` 값 객체를 사용하며, 컨트롤러의 `@PathVariable CustomUuid familyUuid` 로 자동 변환한다.

### 공통 응답

`ApiSuccessResponse.of(data)` 또는 `ApiSuccessResponse.of("메시지", data)` 로 응답한다.

### 에러 처리

`BusinessException(ErrorCode.XXX)` 를 사용하며 HTTP 상태 코드는 `ErrorCode` 가 정한다.

### 시간

`Clock` 빈을 주입받는다. 업무 날짜는 `LocalDate.now(clock.withZone(BusinessTime.ZONE))` 로 구한다.
테스트는 고정 `Clock` 빈으로 바꾸고, 감사 시각과 지출 이력 시각을 함께 움직일 때는 `MutableClock` 을 쓴다.

### 이벤트 기반 사이드이펙트

`Notification` 은 예산 50%/80%/100% 초과 시 생성된다(`BUDGET_50_EXCEEDED`, `BUDGET_80_EXCEEDED`, `BUDGET_100_EXCEEDED`).
`(family_uuid, type, alert_month)` 기준으로 중복을 확인한다(`V9__create_notifications_table.sql`).

AFTER_COMMIT 리스너에서 DB 에 쓰려면 `@Transactional(propagation = REQUIRES_NEW)` 가 필요하다(`BudgetAlertService`).
`@TransactionalEventListener` 는 트랜잭션 밖에서 발행한 이벤트를 기본값으로 버린다. 트랜잭션 안에서 발행하거나 `fallbackExecution = true` 를 준다.

### 캐시 무효화

같은 클래스 안의 호출에는 `@Transactional`, `@Cacheable`, `@CacheEvict`, `@ValidateFamilyAccess` 가 적용되지 않는다.
로직을 별도 빈으로 옮기거나 `TransactionTemplate` 을 쓴다.

쓰기 트랜잭션의 캐시 무효화는 커밋한 뒤(`afterCommit`)에 `CacheManager` 로 한다(`CategoryService.evictFamilyCacheAfterCommit`).
커밋 전에 비우면 그 사이 다른 요청이 옛 값을 다시 캐시에 넣는다. 이미 있는 가족의 데이터를 바꾸는 메서드에는 `@CacheEvict` 를 쓰지 않는다.

---

## Code Conventions

### Entity 규칙

- `@Entity` + `@Getter` + `@Builder` + `@NoArgsConstructor` + `@AllArgsConstructor`
- `@Data` 는 Checkstyle 이 막는다(equals/hashCode 연관관계 무한루프 위험)
- PK: `Long id` (auto_increment), 관계: UUID 기반
- Soft Delete: `status` Enum (`ACTIVE`, `DELETED`). FamilyMember 는 `ACTIVE`, `LEFT`

### DTO 규칙

- `@Getter` + `@Builder` + `@NoArgsConstructor` + `@AllArgsConstructor` (Setter 없음)
- Response DTO 는 `static from(Entity entity)` 정적 팩토리 메서드로 변환

### Service 규칙

- 클래스 레벨에 `@Transactional(readOnly = true)` 기본 적용
- 쓰기 작업 메서드에만 `@Transactional` 추가

### 코드 스타일 (Google Java Style + Naver Convention)

- 포맷은 `./gradlew spotlessApply --no-daemon` 으로 적용한다.
- 검사는 `./gradlew qualityCheck --no-daemon` 으로 실행한다. 규칙의 근거는 [ADR-B22](docs/adr/ADR-B22-static-analysis-tools.md)다.
- google-java-format 이 import를 기본으로 정렬하므로 `spotlessApply` 뒤에는 import 순서를 따로 바꾸지 않는다.
- 한국어 발음 표기 식별자 금지 (`jibun` ❌, `address` ✅)

| 규칙 | 검사 도구 | 뜻 |
| --- | --- | --- |
| `NO_LOMBOK_DATA` | Checkstyle | `lombok.Data` import와 `@Data`, `@lombok.Data` 사용을 막는다. Lombok의 `@Data`는 source retention이라 class 파일을 읽는 ArchUnit으로는 검사할 수 없다. |
| `LAYER_DIRECTION` | ArchUnit | `presentation → application → domain` 방향을 지키고 `infra`는 domain 인터페이스를 구현한다. |
| `CONTROLLERS_DO_NOT_USE_REPOSITORIES` | ArchUnit | presentation은 `domain.repository`와 `infra`에 의존하지 않는다. |
| `SHARED_DOES_NOT_DEPEND_ON_DOMAINS` | ArchUnit | `shared`는 도메인 패키지에 의존하지 않는다. |
| `TRANSACTIONAL_ONLY_IN_APPLICATION` | ArchUnit | `@Transactional`은 application 안에서만 사용한다. |
| `NO_DIRECT_NOW_FOR_BUSINESS_DATE` | ArchUnit | application과 presentation은 업무 날짜에 인자 없는 `now()`를 직접 부르지 않는다. |
| `TESTS_ARE_NOT_TRANSACTIONAL` | ArchUnit | 테스트 클래스와 메서드는 `@Transactional`을 사용하지 않는다. |

ArchUnit 기준 파일은 기존 위반을 새 위반과 구분하는 용도다.
기존 위반을 고친 뒤 기준 파일을 줄일 때만 `-Parchunit.freeze.store.default.allowStoreUpdate=true`를 붙여 `archTest`를 실행한다.
새 위반은 이 옵션으로 기준 파일에 넣지 말고 코드를 고친다.
기준 파일을 처음 만드는 예외적인 수동 작업에서는 `-Parchunit.freeze.store.default.allowStoreCreation=true`와 `-Parchunit.freeze.store.default.allowStoreUpdate=true`를 함께 명시한다.
전체 기준을 다시 만드는 `-Parchunit.freeze.refreeze=true`는 의도적으로 기준을 초기화할 때만 쓴다.
`build.gradle.kts`는 이 세 Gradle 속성을 테스트 JVM 시스템 속성으로 전달한다.

---

## Testing

### Controller 통합 테스트

`AbstractControllerTest` 를 상속:

```java
@DisplayName("Some API 통합 테스트")
class SomeControllerTest extends AbstractControllerTest {

    @Test
    void someTest() throws Exception {
        fixtures.getDefaultUser();
        Family family = fixtures.getDefaultFamily();
        fixtures.categories.category(family).name("식비").build();

        mockMvc.perform(
                get("/api/v1/families/{familyUuid}/categories", family.getUuid().getValue()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));
    }
}
```

`fixtures.getDefaultUser()` 가 SecurityContext 를 설정해 그 사용자로 인증된다.

`AbstractControllerTest` 제공: `mockMvc`, `objectMapper`, `fixtures`, DB 자동 정리

### Service 통합 테스트

`TestFixturesSupport` 를 상속:

```java
class SomeServiceTest extends TestFixturesSupport {
    @Autowired private SomeService someService;
}
```

### 핵심 테스트 원칙

- 테스트의 `@Transactional` 은 ArchUnit 이 막는다. 실제 커밋 여부를 검증하기 위해서다
- **Service/Repository 모킹 금지** — 외부 API만 모킹
- DB: H2 in-memory, MySQL 모드 (`test` 프로파일)
- DB 정리: `@FosSpringBootTest` 가 붙이는 `DatabaseCleanupListener`

---

## Database

- Flyway 마이그레이션: `src/main/resources/db/migration/V{version}__{description}.sql`
- 테이블/컬럼명: `snake_case`, PK: `id BIGINT AUTO_INCREMENT`
- UUID 컬럼: `VARCHAR(36)` + UNIQUE 인덱스
- **스키마 변경은 반드시 Flyway 마이그레이션으로만**
- **기존 적용 마이그레이션 수정 절대 금지** (checksum 충돌)
- 새 V 파일은 타임스탬프 기반(`V20260418_1200__...`)으로 만든다. Flyway 가 버전을 숫자로 비교한다.

**주요 도메인 개념**:

- `expenses.exclude_from_budget` / `categories.exclude_from_budget`: 예산 집계에서 제외하는 플래그 (예: 보험, 저축)
- `categories.type`: `EXPENSE` 또는 `INCOME`. 지출과 반복 지출은 지출 카테고리만, 수입은 수입 카테고리만 쓴다 ([ADR-B23](docs/adr/ADR-B23-category-type.md))
- `categories.is_default`: 종류마다 하나(지출 「미분류」, 수입 「기타 수입」). 카테고리를 지우면 지출과 반복 지출은 미분류로, 수입은 기타 수입으로 옮긴다. 기본 카테고리는 삭제 불가 ([ADR-B23](docs/adr/ADR-B23-category-type.md))

---

## 금지사항

- 프로덕션 코드에 `System.out.println` 을 남기지 않는다. Slf4j `Logger` 를 사용한다.
- Controller 에서 `@Entity` 를 직접 반환하지 않는다. Response DTO 의 `static from(Entity)` 로 변환한다.
