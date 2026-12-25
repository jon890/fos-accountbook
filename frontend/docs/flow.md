# 주요 흐름

여러 기능이 함께 지나는 흐름만 적는다. 화면 하나의 동작은 아래 「상세 설계」 에 링크한 기능 문서에 있다.

## 주요 상호작용

### 처음 들어와서 달력까지

```mermaid
flowchart TD
    ROOT["/"] --> LOGIN{로그인했나}
    LOGIN -- 아니다 --> LAND["소개 화면"] --> OAUTH["구글이나 네이버로 로그인"] --> ROOT
    LOGIN -- 그렇다 --> FAMILY{기본 가족이 있나}
    FAMILY -- 없다 --> CREATE["/families/create 에서 가족 만들기"] --> CAL["/calendar"]
    FAMILY -- 있다 --> CAL
```

기본 가족은 로그인했을 때 먼저 보여 줄 가족이다. 가족을 만들 때는 이름과 종류(가족, 개인)만 받고, 백엔드가 기본 카테고리를 함께 만든다. 월 예산은 설정 화면에서 정한다.

초대를 받은 사람은 초대 링크에서 로그인한 뒤 가족에 들어온다([가족 초대](features/invitation/design.md)).

### 화면을 열고 저장하기

```mermaid
sequenceDiagram
    participant U as 브라우저
    participant P as 화면(Page)
    participant A as Server Action
    participant S as Service
    participant B as 백엔드
    U->>P: 화면을 연다
    P->>A: 조회
    A->>S: 인증과 가족 확인 뒤
    S->>B: 토큰을 붙여 호출
    B-->>S: 응답
    S-->>A: 검증하고 바꾼 값
    A-->>P: 조회 결과
    P-->>U: 그린 화면
    U->>A: 저장
    A->>S: 입력과 권한 검증 뒤
    S->>B: 저장 호출
    B-->>S: 저장 결과
    S-->>A: 검증한 값
    A-->>U: 결과와 새로 받은 화면
```

브라우저는 백엔드를 직접 부르지 않는다. 저장에 성공하면 액션이 그 값을 쓰는 화면을 모두 새로 받게 한다. 지출 하나를 고치면 달력, 내역, 분석, 예산 화면이 함께 바뀐다.

레이어마다 맡는 일은 [코드 구조](code-architecture.md) 에 있다.

### 지출이 예산 알림이 되기까지

1. 한 구성원이 지출을 등록하거나 고친다.
2. 백엔드가 저장을 마친 뒤 그 달 예산 합계를 다시 센다. 고정지출은 빼고 예산 항목의 지출은 넣는다([ADR-B26](../../backend/docs/adr/ADR-B26-monthly-budget-is-total.md)).
3. 월 예산의 50%, 80%, 100% 를 넘었으면 가족 구성원마다 알림을 만든다. 같은 달 같은 단계는 한 번만 만든다.
4. 다른 구성원의 헤더가 1분 안에 읽지 않은 수를 새로 받는다. 알림을 누르면 예산 화면으로 간다.

정기 등록도 백엔드가 정한 날짜에 거래를 만들고 같은 자리에 알린다. 다만 「확인하고 기록」 으로 등록한 정기 지출은 구성원이 [확인 대기](features/recurring/design.md#확인-대기) 에서 금액과 날짜를 확인해야 지출이 되고, 납부 예정 알림을 누르면 그 화면으로 간다. 백엔드 쪽 순서는 [백엔드 흐름](../../backend/docs/flow.md) 이 갖는다.

### 로그인 토큰 갱신

로그인 정보를 읽을 때마다 백엔드 토큰이 5분 안에 만료되는지 본다. 그렇다면 새 토큰을 받아 세션에 넣고, 아니면 가진 토큰을 그대로 쓴다.

갱신에 실패하면 다시 시도하지 않고, 이어지는 요청이 401 을 받아 로그인 화면으로 간다([ADR-F03](adr/ADR-F03-nextauth-jwt-strategy.md), [ADR-F26](adr/ADR-F26-unauthorized-session-redirect.md)).

### 가족 바꾸기

1. 헤더의 선택 상자나 가족 전환 시트에서 가족을 고른다.
2. 서버가 기본 가족을 저장하고, 고른 가족을 전용 쿠키에 담는다. 이때부터 저장은 새 가족으로 간다.
3. 화면을 새 가족으로 다시 받는다. 주소에 남은 이전 가족의 카테고리와 결제수단 필터는 지운다.
4. 같은 브라우저의 다른 탭에도 알려 화면을 새로 받게 한다.

2번이 성공하면 그 뒤의 세션 갱신이 실패해도 새 가족을 보인다. 2번이 실패하면 이전 가족을 그대로 보이고 알린다.

가족 선택 화면과 가족 만들기는 다르다. 가족 선택 화면은 세션이 바뀐 것을 확인한 뒤에만 달력으로 간다. 가족 만들기는 세션이나 화면이 새로 바뀐 것을 확인하지 못하면 가족 선택 화면으로 보낸다.

다른 탭이 화면을 새로 받기 전에 저장하면 화면의 가족과 고른 가족이 다르다. 저장하지 않고 「다른 곳에서 가족을 바꿔 저장하지 않았습니다」 를 알린 뒤 창을 닫고 지금 가족의 화면을 보인다.

거래, 정기 등록, 카테고리, 결제수단, 예산 항목, 할부의 등록과 수정, 초대 링크의 생성과 목록 조회가 모두 같다. 적던 내용은 이전 가족의 것이라 옮기지 않는다([ADR-F44](adr/ADR-F44-screen-family-check.md)).

이때 이전 가족의 알림을 눌러도 이동하지 않고 알린 뒤 지금 가족의 화면을 보인다([알림](features/notifications/design.md#다른-탭에서-가족을-바꾼-뒤)).

## 상세 설계

| 기능 | 문서 |
| --- | --- |
| 헤더, 하단 탭, 메뉴, 로딩과 오류 표시 | [공통 화면 틀](features/app-shell/design.md) |
| 가족 초대 | [가족 초대](features/invitation/design.md) |
| 여러 탭과 느린 망에서 가족 바꾸기 | [가족 전환 설계](../../docs/features/family-switch-race/design.md) |
| 달력 홈 | [달력 홈](features/calendar-home/design.md) |
| 지출과 수입의 등록, 수정, 삭제 | [거래 등록과 수정](features/transaction-entry/design.md) |
| 내역의 지출과 수입 탭 | [거래 내역](features/transaction-list/design.md) |
| 정기 지출과 정기 수입 | [정기 등록](features/recurring/design.md), [반복 수입 설계](../../docs/features/recurring-income/design.md) |
| 할부 | [할부](features/installments/design.md) |
| 분석 | [분석](features/analytics/design.md) |
| 예산과 예산 항목 | [예산](features/budget/design.md) |
| 알림 | [알림](features/notifications/design.md) |
| 카테고리 관리 | [카테고리 관리](features/categories/design.md) |
| 결제수단 관리 | [결제수단 관리](features/payment-methods/design.md) |
| 설정과 외부 연동 토큰 | [설정](features/settings/design.md) |

## 공통 상태와 실패 처리

- **저장 실패**: 액션은 예외를 던지지 않고 실패 결과를 돌려주고, 화면이 그 문구를 토스트로 보인다. 입력 검증에 실패해 백엔드가 필드별 문구를 주면 그 문구를 그대로 보인다. 원본은 [오류 결과 코드](../src/lib/errors/action-error.ts) 다.
- **로그인 만료**: 화면이 조회 결과의 인증 오류를 보고 로그인으로 보낸다. 빈 값으로 숨기지 않는다([ADR-F26](adr/ADR-F26-unauthorized-session-redirect.md)).
- **응답 형식이 어긋남**: 빈 값으로 넘기지 않고 오류로 다루며, 경로와 필드 이름만 로그에 남긴다([ADR-F42](adr/ADR-F42-service-response-validation.md)).
- **조회 재시도**: 조회만 다시 시도하고 저장은 다시 시도하지 않는다([ADR-F31](adr/ADR-F31-get-retry-timeout.md)).

<!-- 문서 양식: flow -->
