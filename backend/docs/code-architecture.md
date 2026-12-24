# fos-accountbook-backend 코드 구조

> 상세 코딩 컨벤션·테스트 패턴·명령어는 `CLAUDE.md` 참고. 이 문서는 계층 구조와 설계 철학만 다룬다.

---

## 패키지 구조 (도메인 기반, [ADR-B16](adr/ADR-B16-domain-package-structure.md))

```
com.bifos.accountbook
├── shared/                  도메인 공통 — 아래 상세
├── expense/                 지출
│   ├── presentation/        Controller, Controller 만 쓰는 Request/Response DTO
│   ├── application/         Service, DTO, Event
│   ├── domain/              Entity, Repository 인터페이스, Value Object, Converter
│   └── infra/               Repository 구현체 (JPA/QueryDSL)
├── income/                  수입 (동일 레이어 구조)
├── category/                카테고리
├── family/                  가족, 멤버십. application/access/ 에 가족 접근 검증 AOP(@ValidateFamilyAccess, FamilyAccessAspect, FamilyValidationService)
├── recurring/               반복 지출과 반복 수입 설정, 자동 기록 스케줄러
├── invitation/              초대
├── notification/            알림, 예산 알림
├── budgetitem/              예산 항목 (이름, 월 한도, 카테고리 묶음. ADR-B25)
├── monthlygoal/             카테고리별 월 목표와 목표 대비 진행. 예산과 따로 저장한다 (ADR-B30)
├── paymentmethod/           가족이 함께 쓰는 결제수단. 다른 도메인을 부르지 않고 family 의 권한 검사와 잠금만 쓴다
├── installment/             할부 기록과 진행 상황 계산. 다른 도메인을 부르지 않는다 (ADR-B27)
├── cardimport/              카드사 화면에서 읽은 거래의 대조와 등록. application/classification/ 은 DB 를 모르는 순수한 분류다 (ADR-B32)
├── dashboard/               대시보드 (read model)
├── user/                    사용자, 인증, 프로필
├── apitoken/                외부 에이전트 연동 토큰 발급, 조회, 폐기 (ADR-B18)
└── config/                  Spring 설정 (캐시, 보안, CORS, QueryDSL, OpenAPI)
```

### shared/ 내부 구조

```
shared/
├── auth/           LoginUser, LoginUserDto, LoginUserArgumentResolver
├── dto/            ApiSuccessResponse, ApiErrorResponse, PaginationResponse
├── exception/      BusinessException, ErrorCode, GlobalExceptionHandler
├── value/          CustomUuid, CodeEnum
├── converter/      UuidConverter (CustomUuid 전용)
├── filter/         RequestResponseLoggingFilter
└── utils/          BusinessTime (Asia/Seoul 업무 시간대 상수)
```

### 도메인별 소유 원칙

| 구성 요소                      | 배치 규칙                                                   |
| ------------------------------ | ----------------------------------------------------------- |
| Status enum (ExpenseStatus 등) | 해당 도메인의 `domain/value/`                               |
| Status converter               | 해당 도메인의 `domain/converter/`                           |
| 이벤트 클래스                  | **발행자** 도메인의 `application/event/`                    |
| 이벤트 리스너                  | **구독자** 도메인의 `application/event/`                    |
| Projection (read model DTO)    | **사용하는** 도메인의 `domain/repository/projection/`       |
| CategoryInfo DTO               | `category/application/dto/` (다른 도메인이 category를 참조) |
| Service 가 받거나 돌려주는 DTO | 해당 도메인의 `application/dto/`                            |

**의존성 방향**: `presentation → application → domain ← infra`
하위 레이어는 상위 레이어를 참조하지 않는다.
presentation은 DTO 변환을 위해 domain의 Entity와 값 타입을 참조할 수 있다.
Controller는 Repository와 infra를 직접 사용하지 않는다.

---

## 도메인 의존성 맵

```
user ◄── family ──► category
  ▲        ▲           ▲
  │        │           │
  │     invitation     ├── expense ──► notification
  │                    │       (event)
  │                    ├── income
  │                    │
  │                    └── recurring ──► notification
  │                              (반복 지출: event, 반복 수입: 같은 트랜잭션 안의 동기 호출, ADR-B29)
  └── dashboard (read model, 여러 도메인 조회)

expense ──► paymentmethod (활성 확인과 이름 조회)
monthlygoal ──► category, dashboard (카테고리별 예산 대상 합계)
cardimport ──► expense, installment, recurring, paymentmethod, category (대조할 기록 조회와 저장)
```

### 서비스 간 의존성 상세

| 서비스                  | 의존 대상 (서비스)                                                        | 비고                                 |
| ----------------------- | ------------------------------------------------------------------------- | ------------------------------------ |
| ExpenseService          | CategoryService, PaymentMethodService, UserService, FamilyValidationService, ExpenseHistoryClock | 쓰기마다 가족 잠금 뒤 고치기 전 값을 남긴다 (ADR-B31) |
| IncomeService           | CategoryService, UserService, FamilyValidationService                     |                                      |
| CategoryService         | ExpenseService, RecurringExpenseService, RecurringIncomeService, IncomeService, BudgetItemService (ObjectProvider) | 카테고리 삭제 시 종류별 이관과 예산 항목 정리 |
| FamilyService           | UserService, CategoryService, UserProfileService, FamilyValidationService | 가족 생성 시 카테고리/프로필         |
| RecurringExpenseService | CategoryService, FamilyValidationService, RecurringExpenseRecorder         | 가족 행 잠금 뒤 설정 변경과 확인     |
| RecurringIncomeService  | CategoryService, FamilyValidationService                                  | 가족 행 잠금 뒤 설정 변경            |
| RecurringIncomeGenerator | CategoryService, IncomeService, RecurringIncomeNotificationService       | 설정 하나를 수입·이력·알림과 한 트랜잭션에 기록 |
| InvitationService       | UserService                                                               | FamilyRepository 직접 참조           |
| NotificationService     | FamilyValidationService                                                   |                                      |
| BudgetAlertService      | —                                                                         | Repository 직접 참조 (이벤트 구독자) |
| DashboardService        | ExpenseHistoryClock                                                       | Repository 직접 참조 (read model). 시각 당시 합계는 가족 잠금 뒤 계산 |
| MonthlyGoalService      | CategoryService                                                           | FamilyRepository, UserRepository, DashboardRepository 직접 참조. 가족 행 잠금 뒤 버전 비교 |
| RecurringExpenseGenerator | RecurringExpenseRecorder                                                | 가족 행 잠금 뒤 오늘 기록할 설정인지 판단 |
| RecurringExpenseRecorder | ExpenseHistoryClock                                                      | 자동 기록과 확인이 함께 쓴다. 지출을 만들기 전에 만든 시각을 정한다 (ADR-B31) |
| RecurringExpenseDueNotifier | DailyNotificationRecorder                                             | 가족 행 잠금 뒤 보낸 표시와 예정 알림을 한 트랜잭션에 저장 |
| BudgetItemService       | CategoryService                                                           | 항목 저장 시 카테고리 검증           |
| PaymentMethodService    | FamilyValidationService                                                   | FamilyRepository 직접 참조. 가족 행 잠금 뒤 같은 이름을 판단한다 |
| InstallmentService      | —                                                                         | `Clock` 으로 이번 달을 정한다        |
| CardTransactionService  | ExpenseReconciliationService, InstallmentReconciliationService, RecurringExpenseService, PaymentMethodService, FamilyValidationService, ExpenseHistoryClock | CategoryRepository 직접 참조(캐시를 보지 않는다). 가족 행 잠금 뒤 대조하고 저장한다 |
| AuthService             | UserService                                                               |                                      |

### 결합 포인트 (향후 MSA 전환 시 해소 대상)

1. **JPA `@ManyToOne` 관계**: Expense↔Family, Income↔Family, FamilyMember↔Family/User, Invitation↔Family/User
2. **동기 호출**: FamilyService→CategoryService. CategoryService는 ObjectProvider로 ExpenseService, RecurringExpenseService, RecurringIncomeService, IncomeService를 조회해 삭제할 카테고리의 종류에 맞게 거래를 이관한다.
3. **FamilyValidationService**: 6개 서비스가 공유하는 AOP 관심사

이미 잘 분리된 부분:

- `RecurringExpense`: String UUID 참조 (JPA 관계 없음) — MSA-ready 패턴
- `Category`, `Notification`: CustomUuid 참조 (JPA 관계 없음)
- `Expense→Notification`: 이벤트 기반 통신

---

## 핵심 패턴

### 인증 흐름

```
프론트엔드 (NextAuth)
    │
    │  소셜 로그인 후 백엔드 /api/v1/auth/social-login 호출
    ▼
백엔드 JWT 발급 (HS512, subject: user.uuid)
    │
    │  Access Token + Refresh Token 반환
    ▼
이후 API 요청: Authorization: Bearer <AccessToken>
    │
    ├── ApiTokenAuthenticationFilter: Bearer fab_ 이면 연동 토큰 주인으로 인증, 허용 목록 밖은 403 (JWT 필터보다 먼저. 상세는 flow.md 7절)
    ├── JwtAuthenticationFilter: 토큰 검증 → SecurityContext 설정
    ├── LoginUserArgumentResolver: @LoginUser → LoginUserDto 주입
    └── FamilyAccessAspect: @ValidateFamilyAccess → 가족 멤버십 AOP 검증
```

- 인증 관련 클래스: `config/security/` (AbstractJwtTokenProvider, JwtTokenProvider, JwtAuthenticationFilter, SocialLoginAssertionVerifier, ApiTokenAuthenticationFilter, ApiTokenAccessPolicy)
- 프론트엔드 인증(NextAuth)은 프론트엔드가 관리. 백엔드는 자체 JWT 와 연동 토큰([ADR-B18](adr/ADR-B18-agent-integration-token.md))만 검증

### 소유권 검증

```java
// Controller: @LoginUser로 인증 사용자 주입
public ResponseEntity<?> endpoint(@LoginUser LoginUserDto loginUser, ...) { }

// Service: @ValidateFamilyAccess AOP → familyUuid 기준 멤버십 자동 검증
@ValidateFamilyAccess
@Transactional
public Response doSomething(@UserUuid CustomUuid userUuid, @FamilyUuid CustomUuid familyUuid, ...) { }
```

모든 가족 리소스는 URL에 `familyUuid` 포함: `/families/{familyUuid}/expenses`

### Repository 패턴

```
{domain}/domain/repository/          인터페이스 선언만
{domain}/infra/repository/impl/      JPA + QueryDSL 구현체
{domain}/infra/repository/jpa/       Spring Data JPA 인터페이스
```

### 이벤트 기반 사이드이펙트

지출 생성/수정 등의 사이드이펙트(알림)는 트랜잭션 분리를 위해 Spring ApplicationEvent 사용:

```java
// expense/application/event/: 이벤트 발행
applicationEventPublisher.publishEvent(new ExpenseCreatedEvent(familyUuid, date));

// notification/application/event/: 트랜잭션 커밋 후 처리, 예외는 삼킴
@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
public void handle(ExpenseCreatedEvent event) { ... }
```

반복 지출 이벤트는 스케줄러가 트랜잭션 밖에서 발행하므로 `fallbackExecution = true` 로 받는다. 구성원별 알림은 새 트랜잭션에 저장하며, 저장 실패 시 알림 전체를 롤백하고 지출은 유지한다.

### 스케줄러 패턴 (반복 지출)

```java
@Component
@RequiredArgsConstructor
public class RecurringExpenseScheduler {

  @Scheduled(cron = "0 0 1 * * ?", zone = "Asia/Seoul")  // 매일 KST 새벽 1시
  public void runDaily() {
    // 1. ACTIVE 설정의 가족 UUID 와 설정 UUID 만 조회
    // 2. 별도 RecurringExpenseGenerator 빈에서 설정마다 트랜잭션으로 가족을 잠그고 다시 읽어 Expense 생성
    //    - 예외는 log.warn 후 해당 설정만 skip, 다음 설정 계속
    // 3. 모든 설정 처리 뒤 가족별 성공 수 집계 → 트랜잭션 밖에서 이벤트 발행
    // 4. 별도 RecurringExpenseDueNotifier 빈에서 가족마다 트랜잭션으로 납부 예정 알림 저장
  }

  @EventListener(ApplicationReadyEvent.class)  // 적용 시작일이 있는 설정만 놓친 날을 보충
  public void runAfterStartup() { ... }
}
```

멱등성: DB UNIQUE constraint로 보장. 재실행 시 중복 생성 없음.

### Clock 주입으로 시간에 의존하는 로직 테스트하기

JPA 감사 시각(`@CreatedDate`, `@LastModifiedDate`)도 `Clock` 빈에서 받는다(`AuditingConfig`). 지출 쓰기는 가족 잠금 뒤 정한 시각을 트랜잭션에 묶어 감사 시각으로 쓴다 ([ADR-B31](adr/ADR-B31-expense-revisions.md)). 감사 시각과 지출 이력 시각을 함께 움직이는 테스트는 `MutableClock` 을 쓴다.

날짜/시간에 의존하는 로직(스케줄러 등)은 `Clock` Bean을 주입하여 테스트 가능성을 확보한다:

```java
// Config: Clock Bean 등록
@Bean
public Clock clock() {
    return Clock.systemDefaultZone();
}

// Generator: 업무 날짜에만 Asia/Seoul 적용
@RequiredArgsConstructor
public class RecurringExpenseGenerator {
    private final Clock clock;

    public boolean generate(CustomUuid familyUuid, CustomUuid uuid) {
        LocalDate today = LocalDate.now(clock.withZone(BusinessTime.ZONE));
        // ...
    }
}

// Test: 고정 날짜 Clock 주입
@TestConfiguration
static class TestClockConfig {
    @Bean @Primary
    public Clock clock() {
        return Clock.fixed(Instant.parse("2026-04-15T00:00:00Z"), ZoneId.of("Asia/Seoul"));
    }
}
```

---

## 테스트 전략

상세한 테스트 피라미드, 필수 시나리오, OpenAPI 계약 검증 방식은 `docs/testing-strategy.md` 참고.

---

## 기술 결정 참조

| ADR     | 결정                                   |
| ------- | -------------------------------------- |
| [ADR-B02](adr/ADR-B02-uuid-dual-key.md) | UUID 이중 키 (내부 BIGINT + 외부 UUID) |
| [ADR-B03](adr/ADR-B03-soft-delete-strategy.md) | Soft Delete — `status` Enum            |
| [ADR-B05](adr/ADR-B05-category-cache-strategy.md) | Category FK 없음 → Caffeine 캐시       |
| [ADR-B08](adr/ADR-B08-event-budget-notifications.md) | 이벤트 기반 예산 알림                  |
| [ADR-B10](adr/ADR-B10-querydsl-dynamic-queries.md) | QueryDSL 동적 쿼리                     |
| [ADR-B12](adr/ADR-B12-recurring-expense-scheduler.md) | Spring @Scheduled 스케줄러             |
| [ADR-B13](adr/ADR-B13-recurring-expense-update.md) | 반복 지출 수정의 적용 시점             |
| [ADR-B16](adr/ADR-B16-domain-package-structure.md) | 도메인 기반 패키지 리팩토링            |

전체 결정 이력: `docs/adr/INDEX.md`

---

## 새 도메인 추가 체크리스트

1. `{domain}/domain/`: Entity (`@Entity`, `@Builder`), Repository 인터페이스, Value Object
2. `{domain}/infra/`: Repository 구현체 (JPA와 QueryDSL)
3. `{domain}/application/`: Service (`@Transactional(readOnly=true)` 기본)와 DTO
4. `{domain}/presentation/`: Controller와 Controller만 쓰는 Request/Response DTO
5. `db/migration/` — Flyway SQL (`V{N}__{description}.sql`)
6. `docs/data-schema.md`: 스키마와 API 엔드포인트 업데이트
7. 기존 삭제/이관 로직에 새 도메인 반영 (예: 카테고리 삭제 시 새 도메인 데이터도 기본 카테고리로 이동)
8. `docs/flow.md` — 사용자 흐름에 새 도메인 시나리오 추가
