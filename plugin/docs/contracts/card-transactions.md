# 카드 거래 가져오기 계약

소비자: 카드사 화면을 읽어 `preview_card_transactions` 와 `submit_card_transactions` 를 부르는 비서

입력과 결과의 칸, 거래의 분류, 취소의 상태는 [카드 거래 가져오기 설계의 API](../../../docs/features/card-transaction-import/design.md#api)가 갖는다. 입력 스키마를 정의한 코드는 [card-transactions.ts](../../src/card-transactions.ts) 다.
사용자에게 묻고 답을 보내는 순서와 거래를 나눠 보내는 규칙은 [카드 내역 절차](../../skills/accountbook-api/references/card-transactions.md)가 갖는다.

이 문서는 가계부 서버의 API 에 플러그인이 더하는 것만 적는다.

## 입력

- `familyUuid` 를 생략하면 다른 도구와 같은 규칙으로 가족을 고른다.
- `categoryName` 은 같은 가족의 지출 카테고리 이름과 비교해 UUID 로 바꾼다. 없거나 찾지 못하면 오류로 막지 않고 UUID 없이 보낸다. 서버가 기본 지출 카테고리로 넣고 `categoryDefaulted: true` 로 알린다. 이름을 보낸 줄이 하나도 없으면 카테고리를 조회하지 않는다.
- 오늘보다 뒤인 날짜, 요청에 없는 거래 번호, 한 거래의 겹친 답처럼 서버만 알거나 서버가 정하는 규칙은 서버가 거절한다.
- `resolutions` 는 등록 도구만 받는다. 미리보기에 보내면 거절한다.

분류와 중복 대조는 하지 않는다. 결과는 서버가 준 것을 그대로 전달한다.

## 오류

| 상황 | 오류 코드 | 저장 |
| --- | --- | --- |
| 칸의 규칙을 어김 | `ACCOUNTBOOK_INVALID_INPUT` 또는 서버가 거절한 `ACCOUNTBOOK_BAD_REQUEST` | 요청 전체를 저장하지 않음 |
| 다른 요청이 같은 거래를 먼저 저장함(서버 코드 `CI001`) | `ACCOUNTBOOK_CARD_TRANSACTION_CONFLICT` | 요청 전체를 저장하지 않음 |
| 등록 요청을 보낸 뒤의 연결 실패, HTTP 5xx, 읽을 수 없는 2xx 응답 | `ACCOUNTBOOK_OUTCOME_UNKNOWN` | 모름 |
| 미리보기나 등록 전 조회의 연결 실패와 HTTP 5xx | `ACCOUNTBOOK_NETWORK`, `ACCOUNTBOOK_UNAVAILABLE` | 없음 |
| 미리보기나 등록 전 조회의 읽을 수 없는 응답 | `ACCOUNTBOOK_INVALID_RESPONSE` | 없음 |

- 결과를 모르거나 다른 요청과 겹쳤으면 같은 입력을 그대로 다시 보낸다. 이미 저장된 거래는 `alreadyRegistered`, 끝낸 취소는 `already_handled` 로 나온다.
- 입력 오류의 `message` 에는 `transactions[2].cardRef` 같은 칸 이름과 규칙만 적는다. 카드 번호나 승인번호를 잘못 넣었을 수 있어 받은 값은 적지 않는다.
- 그 밖의 오류는 [MCP 도구 계약](mcp-tools.md#오류)과 같다.

## 정책

등록 도구는 `WRITE/required`, `outbound: false`, `grant: false`, `attended_only: true` 다. 사람이 있는 실행에서만 부르게 하고 미리 허락해 둘 수 없게 한다. 칸의 뜻은 [plugin 설치 계약](plugin-install.md#connectorjson)에 있다.
