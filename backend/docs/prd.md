# fos-accountbook-backend PRD

> 가족 가계부 백엔드 서비스의 제품 요구사항 문서.
> 기술 구현 세부사항은 `code-architecture.md`, 기술 결정은 `adr/INDEX.md` 참고.

---

## 제품 개요

**fos-accountbook**: 가족 단위 가계부 서비스. 가족 구성원이 공동으로 수입/지출을 기록하고, 예산을 관리하며, 반복 지출을 자동화한다.

**핵심 가치**: 가족 구성원 간 재무 투명성과 공동 관리

**사용자**: 가족 단위 (2~6명). 1인이 Owner로 가족을 생성하고, 초대 링크로 구성원을 추가한다.

---

## 도메인 구조

| 도메인           | 핵심 책임                                    | 엔티티               |
| ---------------- | -------------------------------------------- | -------------------- |
| **user**         | 사용자 인증, 프로필 관리                     | User, UserProfile    |
| **family**       | 가족 생성/관리, 멤버십, 역할(OWNER/MEMBER)   | Family, FamilyMember |
| **category**     | 지출/수입 분류 체계, 기본 카테고리 관리      | Category             |
| **expense**      | 지출 기록, 검색, 예산 제외 플래그            | Expense              |
| **income**       | 수입 기록, 검색                              | Income               |
| **recurring**    | 반복 지출 템플릿, 반복 수입 설정과 월별 처리 이력, 자동 생성·기록 스케줄러 | RecurringExpense, RecurringIncome, RecurringIncomeRun |
| **invitation**   | 가족 초대 링크 생성/수락                     | Invitation           |
| **notification** | 예산 알림, 반복 지출 알림, 고정비 납부 예정 알림, 반복 수입 일별 알림 | Notification         |
| **budgetitem**   | 예산 항목(이름, 월 한도, 카테고리 묶음) 관리 | BudgetItem, BudgetItemCategory |
| **paymentmethod** | 가족이 함께 쓰는 결제수단의 이름과 상태 관리 | PaymentMethod |
| **installment**  | 할부 기록과 진행 상황 계산. 예산과 집계에 넣지 않는다 | Installment |
| **cardimport**   | 카드사 화면에서 읽은 거래를 가계부와 대조해 한 번만 등록 | CardTransaction, CardCancellation |
| **dashboard**    | 월별/일별 통계, 카테고리별 집계, 예산 요약 (read model) | —         |
| **apitoken**     | 외부 에이전트용 연동 토큰 발급/폐기, 토큰 인증 | ApiToken           |

---

## 기능 요구사항

### F1. 인증

- 소셜 로그인 (Google, Naver) → 백엔드 JWT 발급
- Access Token 15분 / Refresh Token 7일
- 모든 API는 `Authorization: Bearer <token>` 필수 (공개 엔드포인트 제외)

### F2. 가족 관리

- 가족 생성 시 기본 카테고리 자동 생성
  - 지출: 미분류, 식비, 카페, 간식, 생활비, 교통비, 쇼핑, 의료, 문화생활, 교육, 기타
  - 수입: 급여, 부수입, 용돈, 기타 수입
- OWNER: 가족 수정/삭제, 초대장 관리
- MEMBER: 데이터 등록/조회 (가족 내 모든 데이터 열람 가능)
- 월 예산 설정 (0 = 미설정)

### F3. 지출/수입

- 가족 범위 내 CRUD
- 카테고리, 날짜 범위, 사용자별 필터링 (페이징)
- 지출: `exclude_from_budget` 플래그로 예산 집계 제외 가능
- Soft Delete (ACTIVE → DELETED)

### F4. 카테고리

- 가족별 카테고리 관리 (색상, 아이콘)
- `is_default=true`: 삭제 불가. 카테고리 삭제 시 해당 지출/반복지출이 기본 카테고리로 이동 (수입은 미구현)
- `exclude_from_budget`: 해당 카테고리의 지출은 예산 집계에서 제외
- Caffeine 캐시 (TTL 10분, [ADR-B05](adr/ADR-B05-category-cache-strategy.md)/B06)

### F5. 반복 지출

- 설정 등록 (이름, 금액, 납부하는 달, 납부일 1~31일이나 말일). 없는 날짜는 그 달의 말일로 본다
- 기록 방식은 정해 둔 금액으로 자동 기록하거나, 구성원이 금액과 날짜를 확인하고 기록한다
- 매일 KST 새벽 1시 스케줄러가 자동 기록하고, 놓친 날은 같은 달 안에서 보충한다 ([ADR-B12](adr/ADR-B12-recurring-expense-scheduler.md))
- 요구사항은 [고정비 납부 주기 스펙](../../docs/features/fixed-cost-cycles/spec.md)
- 멱등성: `(recurring_expense_uuid, year_month)` UNIQUE constraint
- 이름, 금액, 카테고리 수정은 바로, 일정과 기록 방식은 다음 날부터 반영 ([ADR-B13](adr/ADR-B13-recurring-expense-update.md))

### F6. 예산 알림

- 월 예산(전체 예산) 대비 예산 합계 비율 알림: 50%, 80%, 100% 초과 시. 예산 합계의 정의는 [ADR-B26](adr/ADR-B26-monthly-budget-is-total.md)
- 반복 지출 자동 생성 시 알림
- 매달 내지 않는 항목과 확인하고 기록하는 항목은 예정일 7일 전에 이름과 예정일을 한 번 알림
- ACTIVE 구성원마다 알림 생성. 예산 알림은 한 달에 단계별로 하나, 반복 지출 알림은 등록한 날마다, 납부 예정 알림은 보낸 날마다 하나
- 이벤트 기반 ([ADR-B08](adr/ADR-B08-event-budget-notifications.md)): 지출 생성/수정 → 알림 체크

### F7. 초대

- OWNER가 초대 링크 생성 (UUID 기반 토큰, 만료 기한)
- 비로그인 사용자도 토큰으로 초대장 조회 가능
- 수락 시 해당 가족에 MEMBER로 가입

### F8. 대시보드

- 월별 통계: 예산 합계(`monthlyExpense`, [ADR-B26](adr/ADR-B26-monthly-budget-is-total.md)), 총 수입, 예산 대비 비율
- 예산 요약: 그 달의 전체 예산, 생활비, 예산 항목별 쓴 금액과 한도
- 일별 통계: 날짜별 지출 추이
- 카테고리별 지출 비중
- 월별 지출 추이: 기간 범위(from/to) 지정하여 N개월 지출 합계 집계
- 카테고리별 분포: 특정 월의 카테고리별 금액과 비율, 전월 대비 변동률(delta)

### F9. 예산 항목

- 가족 구성원 누구나 예산 항목을 만들고 고치고 지운다 ([ADR-B25](adr/ADR-B25-budget-items.md))
- 항목은 이름(가족 안에서 중복 불가), 월 한도(0 = 한도 없음), 지출 카테고리 한 개 이상을 가진다
- 카테고리 하나는 항목 하나에만 속한다. 수입 카테고리는 넣을 수 없다
- 가족당 ACTIVE 항목은 10개까지다
- 카테고리를 지우면 그 카테고리는 항목에서도 빠진다. 카테고리가 하나도 남지 않은 항목은 지출 합계 0 으로 남는다

### F10. 할부

- 가족 구성원 누구나 할부를 등록하고 고치고 지운다. 지우면 `DELETED` 로 바꾼다
- 할부는 이름, 총 금액, 할부 개월 수(2~60), 첫 결제 월, 메모(선택)를 가진다
- 할부는 지출을 만들지 않고 예산, 예산 알림, 예산 항목, 대시보드 합계에 들어가지 않는다 ([ADR-B27](adr/ADR-B27-installments-outside-budget.md))
- 조회 응답은 업무 날짜의 이번 달 기준으로 월 납부액, 현재 회차, 이번 달 납부액, 남은 금액, 진행 상태를 계산해 담는다

---

## 비기능 요구사항

| 항목     | 현재              | 비고                                             |
| -------- | ----------------- | ------------------------------------------------ |
| 배포     | 단일 서버         | MSA 전환 시 도메인별 분리 가능하도록 설계        |
| 캐시     | Caffeine 로컬     | 분산 환경 시 Redis 전환 ([ADR-B06](adr/ADR-B06-caffeine-local-cache.md))                |
| DB       | MySQL 8.4 LTS     | 도메인별 스키마 분리는 하지 않음 (단일 DB)       |
| 인증     | JWT HS512         | 다중 서버 시 RS256 + JWKS 전환 검토              |
| 스케줄러 | Spring @Scheduled | 분산 환경 시 ShedLock 또는 Quartz 검토 ([ADR-B12](adr/ADR-B12-recurring-expense-scheduler.md)) |

---

## 현재 이니셔티브: 도메인 기반 패키지 리팩토링

### 목표

레이어 중심(`presentation/application/domain/infra`) → 도메인 중심(`expense/`, `category/` 등) 패키지 구조로 전환. 각 도메인 패키지 내에 레이어 구조를 유지한다.

### 동기

- 도메인이 10개로 증가 → "지출 수정하려면 4개 패키지를 넘나들어야 함" 문제
- 도메인 단위 코드 응집도 향상 → 해당 도메인만 보면 전체 흐름 파악 가능
- 향후 MSA 전환 시 도메인 패키지를 그대로 독립 모듈로 추출 가능

### 범위

- **In Scope**: 패키지 구조 변경 (import 경로만 변경, 로직 변경 없음)
- **Out of Scope**: JPA 연관관계 제거, 이벤트 전환, Gradle 멀티모듈 분리

### 성공 기준

1. 전체 빌드와 테스트 통과
2. 각 도메인 패키지가 자체 레이어(presentation/application/domain/infra) 보유
3. 도메인 간 의존은 `shared/` 또는 타 도메인의 public interface를 통해서만

### 제약

- Big Bang 방식 (1 PR)
- DB 스키마 변경 없음
- Spring `@ComponentScan` 범위 변경 없음 (`com.bifos.accountbook` 하위 전체 스캔)
