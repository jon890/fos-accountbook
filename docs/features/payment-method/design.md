# 지출의 결제수단 기술 설계

[스펙](spec.md)의 결제수단을 새 백엔드 모듈 `paymentmethod` 에 두고, 지출은 그 UUID 만 갖는다.

## 요구사항 연결

| ID | 해결 방법 |
| --- | --- |
| REQ1 | `paymentmethod` 모듈의 목록, 추가, 이름 변경, 삭제 API 와 웹의 결제수단 화면 |
| REQ2 | 지출 등록과 수정 요청에 결제수단 UUID 를 받고, 비우는 것은 별도 칸으로 받는다 |
| REQ3 | 지출 응답에 결제수단 UUID 와 이름을 넣고, 목록 조회에 결제수단 조건을 더한다 |
| REQ4 | 지출은 이름을 복사하지 않고 UUID 로 참조한다. 삭제는 상태만 바꾼다 |
| REQ5 | 플러그인이 이름으로 추가 API 를 불러 UUID 를 받은 뒤 지출에 넣는다 |
| REQ6 | 화면 가져오기가 결제수단을 따로 저장하고, 기존 기록은 새 형식과 옛 형식을 모두 대조한다 |
| REQ7 | 합계 쿼리를 고치지 않는다. 마이그레이션은 테이블 하나와 빈 값을 허용하는 칸 하나만 더한다 |

## 책임과 경계

- `paymentmethod`: 결제수단의 이름, 상태와 같은 이름 판단을 맡는다. 배치는 [installment 모듈](../../../backend/src/main/java/com/bifos/accountbook/installment/application/service/InstallmentService.java)을 따른다. 다른 도메인을 부르지 않고 `family` 의 권한 검사와 잠금만 쓴다.
- `expense`: UUID 를 저장하고 등록, 수정, 조회 때 `paymentmethod` 의 서비스를 부른다. 카테고리와 같이 외래 키를 두지 않는다.
- 웹: 페이지에서 Server Action, Service 순서로 부른다. 쓰기 전에 화면의 가족을 확인한다([ADR-F44](../../../frontend/docs/adr/ADR-F44-screen-family-check.md)).
- 플러그인: 이름을 UUID 로 바꾸고, 같은 이름인지는 백엔드가 판단한다.

## 인터페이스와 데이터

### 저장

마이그레이션 `V20261225_1400` 하나로 아래를 더한다.

- `payment_methods`: `id`, `uuid`(유일), `family_uuid`, `name VARCHAR(50)`, `status VARCHAR(20)`(`ACTIVE`, `DELETED`), `created_at`, `updated_at`. 인덱스는 `(family_uuid, status)`, 문자 집합은 `utf8mb4_unicode_ci` 다.
- `expenses.payment_method_uuid VARCHAR(36) NULL` 과 인덱스 `(family_uuid, payment_method_uuid, date)`. 기존 행은 NULL 로 둔다.

이름은 앞뒤 공백을 떼고 연속 공백을 하나로 줄여 저장하고, 소문자로 바꾼 값끼리 비교한다.

### 결제수단 API

경로는 `/api/v1/families/{familyUuid}/payment-methods` 다. 응답 항목은 `{ uuid, name }` 이고, `POST` 응답에는 새로 만들었는지를 나타내는 `created` 를 더한다.

| 요청 | 동작 |
| --- | --- |
| `GET` | 활성 결제수단을 이름순으로 준다 |
| `POST { name }` | 같은 이름의 활성 결제수단이 있으면 그것을 200 으로, 삭제한 것만 있으면 가장 최근 것을 되살려 200 으로 준다. 없으면 만들어 201 로 준다. 되살리면 이름은 새로 받은 표기를 쓴다 |
| `PUT /{uuid} { name }` | 이름을 바꾼다. 다른 활성 결제수단과 같은 이름이면 409 `PAYMENT_METHOD_NAME_DUPLICATED`(`PM002`) |
| `DELETE /{uuid}` | 상태를 `DELETED` 로 바꾼다. 지출은 고치지 않는다 |

다른 가족의 UUID 나 삭제한 UUID 는 404 `PAYMENT_METHOD_NOT_FOUND`(`PM001`)다. 공백을 정리한 이름이 1~50자가 아니면 400 이다.

### 지출 API

- 등록 요청에 선택 칸 `paymentMethodUuid` 를 더한다. 활성 결제수단만 받는다.
- 수정 요청에 `paymentMethodUuid` 와 `clearPaymentMethod` 를 더한다. 지금 수정 규칙에서 빈 값은 "바꾸지 않음" 이므로 비우기는 `clearPaymentMethod: true` 로 받는다. 둘을 함께 보내면 400 이다. 지금 값과 같은 UUID 는 삭제한 결제수단이어도 받는다.
- 응답에 `paymentMethodUuid`, `paymentMethodName` 을 더한다. 둘 다 없으면 `null` 이다. 삭제한 결제수단의 이름도 준다. 목록은 한 페이지의 UUID 를 모아 한 번에 읽는다.
- 목록 조회에 선택 조건 `paymentMethodId` 를 더한다. 이름은 기존 `categoryId` 에 맞춘다.
- 결제수단만 바꿔도 고치기 전 값을 한 줄 남긴다. 남기지 않으면 시각 당시 합계가 이 지출을 추적하지 못한 것으로 센다([ADR-B31](../../../backend/docs/adr/ADR-B31-expense-revisions.md)). 이력 테이블에 칸은 더하지 않는다.

연동 토큰은 결제수단의 `GET` 과 `POST` 만 부를 수 있다. 허용 목록 코드와 [연동 토큰 문서](../../../backend/docs/features/api-tokens/design.md) 의 표, [ADR-B18](../../../backend/docs/adr/ADR-B18-agent-integration-token.md) 의 결정 문장을 함께 고친다.

### 웹

- 응답 타입과 스키마의 `paymentMethodUuid`, `paymentMethodName` 은 `null` 과 칸 없음을 모두 받는다. 백엔드를 이전 버전으로 되돌려도 내역 화면이 응답 검증에서 멈추지 않는다.
- 거래 창의 지출에만 메모 위에 결제수단 선택 칸을 둔다. 첫 항목은 `선택 안 함`, 마지막 항목은 `새 결제수단` 이다. `새 결제수단` 을 고르면 이름 칸과 추가 버튼이 나오고, 추가하면 바로 저장해 선택한다. 수정하는 지출의 결제수단이 삭제됐으면 그 이름을 목록에 함께 보인다.
- 수정 창은 결제수단이 창을 열 때와 달라진 경우에만 값을 보낸다. 환급액 기능(#571)의 환급과 날짜도 같은 방식이다. 다른 사람이 그 사이 고친 값을 덮지 않는다.
- 종류를 수입이나 정기 등록으로 바꾸면 결제수단 선택을 비운다.
- 내역 행의 부가 정보에 이름을 보이고, 기간과 카테고리 옆의 필터에 결제수단을 더한다. 주소 값은 `paymentMethodId` 다. 탭이나 가족을 바꾸면 카테고리 필터와 같이 지운다.
- 결제수단으로 거르는 동안에는 카테고리별 지출 요약을 숨긴다. 요약은 결제수단을 반영하지 않아 목록과 합계가 달라진다.
- 전체 메뉴의 가계부 묶음에 `결제수단`(`/payment-methods`)을 더한다. 화면은 목록, 추가, 이름 변경, 확인창을 거친 삭제만 둔다.

### 플러그인

- 새 도구 `list_payment_methods`(`READ`, 승인 없음)는 `{ uuid, name }[]` 를 준다.
- `create_expense`, `update_expense`, `list_expenses` 에 `paymentMethodName`(1~50자)을 더한다. `update_expense` 는 `clearPaymentMethod: true` 도 받는다. 등록과 수정은 추가 API 로 UUID 를 얻고, 응답의 `created` 가 참이면 결과에 `paymentMethodCreated: true` 를 넣는다. `list_expenses` 는 목록에서 이름을 찾고, 없으면 `ACCOUNTBOOK_PAYMENT_METHOD_NOT_FOUND` 와 이름 목록을 준다. 조회는 결제수단을 만들지 않는다.
- 추가 API 는 다시 불러도 안전하므로 연결 실패와 5xx 를 결과 불명이 아니라 다시 시도할 수 있는 오류로 준다. 이때 지출은 보내지 않는다. 결제수단을 새로 만든 뒤 지출이 실패하면 오류 옆에 `paymentMethodCreated: true` 를 둔다. 다시 부르면 있는 것으로 나와 만든 사실을 알릴 기회가 없다.
- 목록 파일의 지출에 `paymentMethodName` 칸을 더한다.
- 스킬에는 "비슷한 이름이 목록에 있으면 그 이름을 쓴다" 를 적는다. 본문 길이 제한에 걸리면 `references/` 로 옮긴다.

### 토스 화면 가져오기

입력의 `paymentMethod` 상한을 200자에서 50자로 낮춘다. 등록할 때 `description` 에는 화면의 설명만, 결제수단은 UUID 로 보낸다. 수입은 결제수단 칸이 없으므로 지금처럼 설명에 붙인다.

미리보기 후보에 `paymentMethodName` 을, 결과에 새로 만들 이름의 목록 `newPaymentMethods` 를 더한다. 미리보기는 결제수단을 만들지 않는다. 등록 도구는 첫 지출을 보내기 전에 필요한 결제수단을 모두 만든다.

지출의 기존 기록은 날짜와 금액이 같은 것 가운데 아래 순서로 한 건씩 짝짓는다. 이름은 백엔드와 같이 공백을 정리하고 소문자로 바꿔 비교한다.

1. `exact`: 설명과 결제수단 이름이 모두 같다. 둘 다 결제수단이 없는 것도 같다고 본다. 또는 기록의 설명이 옛 형식 `설명 | 결제수단` 과 같다. 이때 기록에 달린 결제수단은 보지 않는다. 이름까지 같은 기록을 옛 형식 기록보다 먼저 짝짓는다. 두 형식이 섞인 날에 다른 거래의 짝을 가져가지 않게 하려는 것이다.
2. `description-only`: 설명만 같다. 기록의 결제수단이 없거나 이름이 다른 경우다. 지금처럼 미리보기에서 따로 보여 사용자가 확인한다. 마지막으로 옛 형식에서 결제수단만 다른 기록도 여기에 넣는다. 비서가 화면의 이름을 목록의 비슷한 이름으로 고쳐 보내면 옛 기록과 이름이 달라져 다시 등록되기 때문이다.

완전한 하루의 거래만 가져오므로 설명과 금액이 같고 카드만 다른 두 거래도 한 건씩 짝지어 구별된다. 결제수단의 이름을 바꾼 뒤 다시 가져와도 새 거래로 보지 않는다. 묶음 ID 의 계산은 지금 방식을 유지한다.

## 실패와 일관성

- 추가, 되살리기, 이름 변경, 삭제는 가족 행을 먼저 잠근다([FamilyRepository](../../../backend/src/main/java/com/bifos/accountbook/family/domain/repository/FamilyRepository.java)의 `lockActiveByUuid`). 잠근 뒤 같은 이름을 잠금 조회로 읽는다. 일반 조회는 잠금 전의 값을 볼 수 있다. 그래서 동시에 같은 이름을 추가해도 하나만 생긴다.
- 결제수단을 쓰는 트랜잭션은 격리 수준을 `READ COMMITTED` 로 둔다. MySQL 기본값인 `REPEATABLE READ` 의 잠금 조회는 인덱스의 빈 구간까지 잠근다. 그러면 서로 다른 가족이 첫 결제수단을 동시에 추가할 때 서로의 삽입을 막아 교착이 난다.
- 지출을 등록하거나 고칠 때도 가족을 잠근 뒤 결제수단의 활성 상태를 잠금 조회로 확인한다. 삭제와 겹치면 먼저 커밋한 쪽을 따른다.
- 화면 가져오기에서 결제수단을 만든 뒤 지출 등록이 실패하면 결제수단은 남는다. 다시 가져오면 같은 이름을 쓴다.
- 배포는 백엔드, 웹, 플러그인 순서다. 새 칸은 모두 선택이라 이전 웹과 플러그인이 그대로 동작한다.

되돌리는 방법: 플러그인, 웹, 백엔드 순서로 이전 버전을 배포한다. 새 테이블과 칸은 남긴다. 이전 백엔드는 이 칸을 읽지 않고 빈 값이 허용돼 등록도 된다. 그동안 결제수단은 보이지 않지만 다시 배포하면 돌아온다. 이전 플러그인은 설명만 저장된 토스 거래를 `description-only` 로 알아본다.

## 검증 전략

| 대상 | 확인할 것 |
| --- | --- |
| 백엔드 통합 테스트(H2) | REQ1, REQ2, REQ3, REQ4 의 API 동작, 다른 가족 거절, 연동 토큰 허용 경로. REQ7 은 환급이 있는 지출에 결제수단을 넣고 바꾸고 비운 전후의 예산 요약과 시각 당시 합계가 같은지 본다 |
| 백엔드 MySQL 테스트 | 같은 이름을 동시에 추가하면 하나만 생긴다. 새 마이그레이션이 엔티티와 맞는다(`backend/scripts/check-migrations-mysql.sh`) |
| 웹 테스트 | 선택, 새로 추가, 비우기, 삭제한 결제수단이 달린 지출의 수정, 필터 주소, 요약 숨김, 가족을 바꾼 뒤의 저장 거절 |
| 플러그인 테스트 | REQ5 의 이름 처리, REQ6 의 짝짓기, 도구 설명과 목록 파일 칸, 다시 만든 배포 번들의 일치 |

테스트마다 한국어 시나리오 설명을 붙인다.

확인할 예외:

- REQ1: 대소문자나 공백만 다른 이름을 다시 추가하면 기존 것을 준다. 자기 이름의 표기만 바꾸는 것은 409 가 아니다.
- REQ4: 삭제한 이름을 다시 추가하면 같은 UUID 로 되살아나 지난 지출도 다시 걸러진다.
- REQ2: 삭제한 결제수단을 다른 지출에 새로 넣으면 404 다.
- REQ6: 같은 날 같은 금액과 설명으로 카드만 다른 두 건은 각각 등록된다.
- REQ6: 토스에서 가져온 뒤 결제수단의 이름을 바꾸거나, 옛 형식 기록에 웹에서 결제수단을 골라도 다시 등록되지 않는다.
- REQ6: 옛 형식 기록 하나에 화면 거래 두 건이면 한 건만 이미 등록된 것이다.

## 결정

| ID | 결정 | 답 | 누가 | 근거 |
| --- | --- | --- | --- | --- |
| DECISION1 | 지출에 저장할 값 | 이름이 아니라 UUID 를 저장한다 | 작성자 | 이름을 바꿀 때 지난 지출을 고치지 않는다. 카테고리와 참조 방식이 같다 |
| DECISION2 | 같은 이름의 중복 방지 | DB 유일 키 대신 가족 잠금으로 막는다 | 작성자 | 삭제한 행이 남아 이름에 유일 키를 걸면 삭제한 이름으로 바꾸지 못한다. 가족 잠금은 이미 쓰는 방식이다 |
| DECISION3 | 추가 API 의 중복 처리 | 오류 대신 있는 결제수단을 준다 | 작성자 | 플러그인과 카드 거래 가져오기가 조회와 추가를 나누지 않아도 되고, 다시 불러도 안전하다 |
| DECISION4 | PR 경계 | 백엔드 PR 이 웹의 타입과 응답 스키마도 고치고, 화면은 다음 PR 로 낸다 | 작성자 | 응답 칸과 웹 스키마는 같은 PR 에서 고치는 [저장소 규칙](../../../frontend/docs/data-schema.md)을 지키면서 화면 검토를 나눈다 |

새 ADR 은 만들지 않는다. 기존 참조 방식과 잠금 방식을 그대로 쓴다.

## PR 나눔

| 번호 | 이름 | 맡는 요구사항 | 앞 PR |
| --- | --- | --- | --- |
| 1 | 백엔드 결제수단과 지출 연결 | REQ1, REQ2, REQ3, REQ4, REQ7 | - |
| 2 | 웹 결제수단 화면과 필터 | REQ1, REQ2, REQ3, REQ4 | 1 |
| 3 | 플러그인 결제수단과 토스 가져오기 | REQ5, REQ6 | 1 |

PR 2 와 3 은 함께 진행할 수 있다. PR 1 은 환급액 기능(#571)의 구현이 머지된 뒤에 시작한다. `refundAmount`, `refundedOn`, `netAmount` 가 이미 있다고 보고 만든다. 두 기능이 지출 엔티티, 요청과 응답, 웹 거래 창, 플러그인의 지출 도구를 함께 고친다.

- PR 1: `backend` 의 새 모듈 `paymentmethod`, `expense` 의 엔티티, 요청과 응답 DTO, 서비스, 저장소, 컨트롤러, `ErrorCode`, `ApiTokenAccessPolicy`, 새 마이그레이션, `backend/docs` 의 `data-schema.md`, `flow.md`, `code-architecture.md`. 웹은 `frontend/src/types/expense.ts` 와 `frontend/src/lib/schemas/responses/transaction.ts`.
- PR 2: `frontend/src/components/transactions` 의 `forms/TransactionFormFields.tsx`, `dialogs/AddTransactionDialog.tsx`, `dialogs/EditTransactionDialog.tsx`, `TransactionRow.tsx`. `frontend/src/actions/expense`, `frontend/src/services/expense`, 내역 화면의 `_components/filter-state.ts`, `_components/FilterSheet.tsx`, `_components/FilterChips.tsx`, `_components/TransactionsTabs.tsx`, `_components/TransactionsPageClient.tsx`, `page.tsx`, `frontend/src/components/expenses/list`(필터 적용 여부 판단 포함), `frontend/src/lib/client/refresh-after-family-switch.ts`. 새 화면 `payment-methods` 와 메뉴, `frontend/browser/fake-backend.mjs`, `frontend/docs/features` 의 `transaction-entry` 와 `transaction-list`.
- PR 3: `plugin/src` 의 `tools.ts`, `client.ts`, `payment-methods.ts`(새 파일), `screenshot-contracts.ts`, `screenshot-tools.ts`, `connector.json`, `docs/contracts` 의 `mcp-tools.md` 와 `screenshot-import.md`, 스킬, `CHANGELOG.md`, 버전, `dist` 번들.
