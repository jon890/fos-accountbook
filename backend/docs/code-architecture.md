# 코드 구조

`backend/` 의 새 파일을 어디에 두고 무엇을 불러 쓸 수 있는지 정한다. 코딩 규칙과 명령은 [CLAUDE.md](../CLAUDE.md) 에 있다.

패키지는 도메인으로 먼저 나누고 그 안을 네 레이어로 나눈다([ADR-B16](adr/ADR-B16-domain-package-structure.md)).

## 디렉터리 배치

### 큰 폴더

아래 표의 `<기본>` 은 `src/main/java/com/bifos/accountbook` 이다.

| 폴더 | 넣는 것 | 넣지 않는 것 |
| --- | --- | --- |
| `<기본>/<도메인>/` | 도메인 하나의 코드 전부 | 여러 도메인이 쓰는 도구 |
| `<기본>/shared/` | 로그인 사용자 주입, 공통 응답, 예외, UUID 값 객체, 로깅 필터, 업무 시간대 | 도메인을 아는 코드 |
| `<기본>/config/` | Spring 설정. 보안, 캐시, CORS, QueryDSL, OpenAPI, Clock | 업무 규칙 |
| `src/main/resources/db/migration/` | Flyway 마이그레이션 | 이미 적용한 파일의 수정 |
| `src/test/` | 테스트. 도메인마다 같은 이름의 폴더를 둔다 | 앱 코드 |
| `docs/features/` | 백엔드만의 기능 설계 | 웹이나 플러그인과 함께 바꾸는 기능. 저장소 루트의 `docs/features/` 에 둔다 |

### 도메인 안의 레이어

| 폴더 | 넣는 것 | 넣지 않는 것 |
| --- | --- | --- |
| `presentation/` | 컨트롤러와 컨트롤러만 쓰는 DTO | 저장소 호출, 업무 규칙 |
| `application/` | 서비스, 서비스가 주고받는 DTO, 이벤트와 리스너, 스케줄러 | SQL |
| `domain/` | 엔티티, 상태 값과 변환기, 저장소 인터페이스와 조회 결과 | Spring Data 와 QueryDSL 구현 |
| `infra/` | 저장소 구현. JPA 와 QueryDSL | 업무 규칙 |

### 도메인

| 폴더 | 맡는 것 |
| --- | --- |
| `user/` | 사용자, 로그인과 토큰 갱신, 프로필 |
| `family/` | 가족, 구성원, 역할. 다른 도메인이 쓰는 가족 권한 검사는 `application/access/` 에 있다 |
| `invitation/` | 가족 초대 |
| `category/` | 지출과 수입 카테고리, 기본 카테고리, 카테고리 캐시 |
| `paymentmethod/` | 가족이 함께 쓰는 결제수단. 가족의 권한 검사와 잠금 말고는 다른 업무 도메인을 부르지 않는다 |
| `expense/` | 지출, 환급액, 고치기 전 값 |
| `income/` | 수입 |
| `recurring/` | 반복 지출과 반복 수입 설정, 자동 기록, 확인하고 기록 |
| `budgetitem/` | 예산 항목 |
| `monthlygoal/` | 카테고리별 월 목표와 진행. 예산과 따로 저장한다([ADR-B30](adr/ADR-B30-monthly-goals.md)) |
| `installment/` | 할부 기록과 진행 계산. 다른 업무 도메인의 서비스를 부르지 않는다 |
| `cardimport/` | 카드사 화면에서 읽은 거래의 대조와 등록. `application/classification/` 은 DB 를 모르는 순수한 분류다([ADR-B32](adr/ADR-B32-card-transaction-number.md)) |
| `notification/` | 앱 알림, 예산 알림 |
| `dashboard/` | 여러 도메인을 읽어 내는 통계와 예산 요약. 자기 테이블은 없다 |
| `apitoken/` | 외부 에이전트가 쓰는 연동 토큰 |

## 새 파일을 둘 자리

1. 서비스가 받거나 돌려주는 DTO 는 `application/dto/` 에 둔다. 컨트롤러만 쓰면 `presentation/` 에 둔다.
2. 상태 값은 `domain/value/`, DB 변환기는 `domain/converter/` 에 둔다.
3. 저장소 인터페이스는 `domain/repository/`, 조회 결과는 그 아래 `projection/` 에 둔다. 구현은 `infra/repository/impl/`, Spring Data 인터페이스는 `infra/repository/jpa/` 에 둔다.
4. 이벤트는 내는 도메인의, 리스너는 받는 도메인의 `application/event/` 에 둔다.
5. 동적 조건이 붙는 조회는 QueryDSL 로 쓴다([ADR-B10](adr/ADR-B10-querydsl-dynamic-queries.md)).
6. 가족의 기록을 다루는 경로는 `/families/{familyUuid}/` 아래에 둔다.

새 도메인을 만들면 아래도 함께 한다.

- 마이그레이션을 더하고 [저장 형식 목차](data-schema.md#저장-형식-목차) 에 넣는다.
- 카테고리를 가리키면 [카테고리를 지울 때](flow.md#카테고리를-지울-때) 옮길 대상에 넣는다. 가족을 지울 때 정리할지도 정한다.
- 위의 도메인 표에 한 줄을 더한다. 다른 도메인과 주고받으면 [주요 흐름](flow.md) 에도 적는다.

## 의존 방향

```text
presentation → application → domain ← infra
```

- 레이어는 화살표를 거슬러 부르지 않는다. 컨트롤러는 저장소와 `infra` 를 쓰지 않고, 응답으로 바꾸려고 엔티티와 값은 읽을 수 있다.
- `shared` 는 도메인을 모른다.
- `@Transactional` 은 `application` 에만 붙인다.

이 규칙은 [ArchUnit 규칙](../src/test/java/com/bifos/accountbook/architecture/ArchitectureRules.java) 이 검사한다([ADR-B22](adr/ADR-B22-static-analysis-tools.md)).

도메인끼리는 서비스를 부르거나 이벤트로 알린다.

```mermaid
flowchart LR
    invitation --> family
    family --> user
    family --> category
    expense --> category
    expense --> paymentmethod
    income --> category
    recurring --> category
    recurring --> income
    budgetitem --> category
    cardimport --> category
    cardimport --> expense
    cardimport --> installment
    cardimport --> recurring
    cardimport --> paymentmethod
    monthlygoal --> category
    monthlygoal --> dashboard
    recurring -- 반복 수입, 납부 예정 --> notification
    expense -. 이벤트 .-> notification
    recurring -. 반복 지출 이벤트 .-> notification
```

- 가족의 기록을 다루는 도메인은 모두 `family` 의 권한 검사를 쓴다. 그림에는 그리지 않았다.
- `dashboard` 와 예산 알림은 여러 도메인의 저장소를 직접 읽는다. `cardimport` 는 카테고리 저장소만 직접 읽고 나머지는 서비스를 부른다.
- 카테고리를 지울 때는 반대로 `category` 가 지출, 수입, 반복 거래, 예산 항목의 서비스를 부른다. 서로 가리키게 되므로 `ObjectProvider` 로 늦게 얻는다.
- 지출과 수입은 가족을 JPA 관계로 잇고 카테고리와 사용자는 UUID 로만 잇는다. 가족은 거래 컬렉션을 갖지 않는다([ADR-B24](adr/ADR-B24-family-without-transaction-collections.md)).

## 이름 규칙

| 대상 | 규칙 |
| --- | --- |
| 저장소 | 인터페이스 `*Repository`, 구현 `*RepositoryImpl`, Spring Data `*JpaRepository` |
| 요청과 응답 | `*Request`, `*Response` |
| 조회 결과 | `*Projection` |
| 이벤트와 리스너 | `*Event`, `*EventListener` |
| 마이그레이션 | `V<날짜>_<시각>__<설명>.sql`. 날짜와 시각은 `20261202_1300` 꼴이다 |
| 테스트 | `*Test.java` |

<!-- 문서 양식: code-architecture -->
