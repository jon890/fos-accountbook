# 코드 구조

`frontend/` 의 새 파일을 어디에 두고 무엇을 불러 쓸 수 있는지 정한다. 코딩 규칙과 금지사항은 [CLAUDE.md](../CLAUDE.md) 에 있다.

## 디렉터리 배치

| 폴더 | 넣는 것 | 넣지 않는 것 |
| --- | --- | --- |
| `src/app/` | 라우트, 레이아웃, 전역 스타일 | API 직접 호출. [액션을 거친다](#화면이-액션을-거치는-이유) |
| `src/app/(authenticated)/` | 로그인해야 보는 화면. 화면마다 폴더를 둔다 | 로그인 확인. 이 그룹의 레이아웃이 한다 |
| `src/app/(authenticated)/<화면>/_components/` | 그 화면만 쓰는 컴포넌트 | 둘 이상의 화면이 쓰는 컴포넌트 |
| `src/actions/<도메인>/` | Server Action. 인증, 입력과 권한 검증, 화면 다시 받기([ADR-F04](adr/ADR-F04-actions-services-separation.md)) | API 호출, 데이터 변환 |
| `src/services/<도메인>/` | 백엔드 호출, 조회 조건 만들기, 응답 변환 | `"use server"`, 인증 확인, 화면 다시 받기 |
| `src/components/ui/` | shadcn 기반 기본 부품([ADR-F07](adr/ADR-F07-shadcn-tailwind-css.md)) | 도메인을 아는 컴포넌트 |
| `src/components/layout/` | 헤더, 하단 탭 같은 공통 틀 | 화면 하나의 내용 |
| `src/components/<도메인>/` | 도메인 컴포넌트 | 백엔드 직접 호출 |
| `src/lib/server/` | HTTP 클라이언트, 인증, 요청 안의 캐시 | 브라우저에서 부르는 코드 |
| `src/lib/client/` | 브라우저에서 쓰는 도구 | 서버 환경 변수 |
| `src/lib/schemas/` | 입력 검증 스키마([ADR-F06](adr/ADR-F06-zod-runtime-validation.md)) | 응답 검증 |
| `src/lib/schemas/responses/` | 백엔드 응답 검증 스키마([ADR-F42](adr/ADR-F42-service-response-validation.md)) | 입력 검증 |
| `src/lib/utils/`, `src/lib/errors/`, `src/lib/env/` | 순수 함수, 오류 종류와 결과 형식, 환경 변수 | 화면과 백엔드 호출 |
| `src/hooks/` | 여러 컴포넌트가 쓰는 React 훅 | 한 화면만 쓰는 훅 |
| `src/types/` | 여러 레이어가 쓰는 타입 | 파일 하나만 쓰는 타입 |
| `src/__tests__/`, `src/test-fixtures/` | Jest 테스트와 표본 | 브라우저 테스트 |
| `browser/` | 가짜 백엔드로 화면을 확인하는 Playwright 테스트([ADR-F34](adr/ADR-F34-browser-tests-fake-backend.md)) | 느린 망 재현 |
| `e2e/` | 느린 망과 여러 탭에서 가족을 바꾸는 테스트 | 화면 배치 확인 |
| `scripts/` | 저장소 검사 스크립트 | 앱 코드 |

## 새 파일을 둘 자리

1. 화면 하나만 쓰는 컴포넌트는 그 화면의 `_components/` 에, 둘 이상이 쓰면 `src/components/<도메인>/` 에 둔다.
2. 새 도메인은 `src/services/`, `src/actions/`, `src/components/` 에 같은 이름의 폴더를 만들고, 타입은 `src/types/`, 응답 스키마는 `src/lib/schemas/responses/` 에 둔다.
3. 화면은 `src/app/(authenticated)/` 에 서버 컴포넌트로 만든다. 상태나 이벤트가 필요한 부분만 클라이언트 컴포넌트로 나누고, 경계는 되도록 안쪽에 둔다([ADR-F02](adr/ADR-F02-server-components-first.md)).
4. 서비스와 액션에는 테스트를 `src/__tests__/` 에 더한다. 범위는 [테스트 전략](testing-strategy.md) 을 따른다.
5. 색, 글꼴 같은 디자인 토큰은 [전역 스타일](../src/app/globals.css) 한 곳에만 정의한다([ADR-F13](adr/ADR-F13-oklch-color-system.md)).

## 의존 방향

```text
src/app → src/actions → src/services → src/lib/server/api → 백엔드
```

- 화살표를 거슬러 부르지 않는다. 서비스는 액션을, 액션은 화면을 부르지 않는다.
- 컴포넌트는 백엔드를 직접 부르지 않는다. 액션을 부르거나 화면이 넘긴 값을 쓴다.
- 브라우저 코드는 서버 환경 변수(`serverEnv`)를 부르지 않는다.
- 브라우저의 화면 이동은 공용 훅 `useAppRouter` 로만 한다([ADR-F39](adr/ADR-F39-navigation-pending-feedback.md)). `next/navigation` 의 `useRouter` 를 직접 쓰면 [ESLint 설정](../eslint.config.mjs) 이 막는다.
- 화면 이동을 위한 `redirect()` 는 화면과 `proxy.ts` 가 부른다. 액션은 부르지 않고 실패 결과를 돌려준다. 같은 액션을 부르는 다른 곳까지 이동에 휘말리지 않게 하기 위해서다.

요청 하나가 이 레이어를 지나는 순서와 실패 처리는 [흐름 문서](flow.md) 에 있다.

### 화면이 액션을 거치는 이유

화면이 `serverApiGet` 을 직접 부르면 인증 확인(`requireAuth`)을 빠뜨리기 쉽고, 오류 처리가 화면마다 흩어진다. 액션을 거치면 결과가 `ActionResult` 하나로 모인다.

화면이 백엔드 경로를 알게 되면 서비스를 나눈 뜻도 없어진다([ADR-F04](adr/ADR-F04-actions-services-separation.md)).

## 가족 권한 확인

가족의 자료를 다루는 Server Action 은 아래 세 패턴 가운데 하나로 권한을 확인한다. 로그인만 확인하면 클라이언트가 다른 가족의 UUID 를 넣어 그 가족의 자료를 고칠 수 있다.

| 패턴 | 언제 | 확인하는 방법 |
| --- | --- | --- |
| A. 고른 가족 하나 | 대부분의 액션 | 세션에서 고른 가족(`getSelectedFamilyUuid()`)을 쓴다. 저장이나 삭제에서 가족을 인자로도 받으면 둘을 비교하고 다르면 거절한다 |
| B. 여러 가족 | 설정처럼 내가 속한 여러 가족을 다룰 때 | `assertFamilyAccess(familyUuid)` 로 내가 속한 가족인지 확인한다 |
| C. 항목의 소유 | 항목의 UUID 만 받고 백엔드가 고른 가족의 것인지 보지 않을 때 | 고른 가족의 목록에 그 항목이 있는지 확인한다. 초대 링크 취소가 쓴다 |

등록과 수정, 초대 링크의 생성과 목록 조회, 알림 열기는 패턴 A 가운데서도 화면이 보던 가족을 받아 `requireScreenFamily()` 로 대조한다. 이유와 대조하지 않는 곳은 [가족 전환 설계](../../docs/features/family-switch-race/design.md#저장할-때-화면의-가족을-대조한다) 에 있다.

수입 목록과 카테고리 목록 조회는 인자로 받은 가족을 비교하지 않고 그대로 쓴다. 이때 구성원인지는 백엔드가 확인한다.

- 백엔드도 권한을 확인하지만 거기에만 맡기지 않는다. 백엔드의 확인이 하나 빠지면 바로 다른 가족의 자료가 열리기 때문이다.
- 세 패턴을 헬퍼 하나로 합치지 않는다. 받는 값이 서로 달라 인자 분기가 복잡해지고, 부르는 곳에서 어느 패턴인지 보이지 않는다.

## 이름 규칙

| 대상 | 규칙 |
| --- | --- |
| Server Action | `<동작>-<도메인>-action.ts`. 도메인 하나를 `index.ts` 에 모은 곳도 있다 |
| 액션 폴더 안에서만 쓰는 보조 파일 | `_*.ts` |
| 서비스 | `<도메인>-service.ts` |
| 화면의 클라이언트 컴포넌트 | `*Client.tsx` |
| Jest 테스트 | `*.test.ts`, `*.test.tsx` |
| 브라우저 테스트 | `browser/*.spec.ts` |
| 느린 망 테스트 | `e2e/*.e2e.ts` |

<!-- 문서 양식: code-architecture -->
