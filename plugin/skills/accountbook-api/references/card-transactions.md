# 카드 내역 가져오기

카드사 화면에서 읽은 거래를 `submit_card_transactions`로 한 번에 넣는다. 같은 구매인지는 가계부 서버가 판정한다. 직접 비교하거나 `create_expense`로 한 건씩 넣지 않는다.

사용자가 이 대화에서 가져오기를 시작했을 때만 등록한다. 사람이 없는 예약 실행에서는 등록하지 않는다.
카드 번호는 화면에 보이는 끝 네 자리만 쓴다. 전체 번호를 묻거나 보내지 않는다. 승인번호와 거래 번호는 사용자에게 보여 주지 않고 파일에도 저장하지 않는다.

## 읽을 기간

카드마다 정한다.

- 구매: 빠진 기간 없이 등록까지 마친 마지막 거래 날짜의 7일 전부터 읽는다. 처음이거나 그 날짜를 모르면 30일 전부터 읽고, 그보다 오래 비었을 수 있으면 시작일을 묻는다.
- 취소: 구매를 읽기 시작한 날과 30일 전 가운데 이른 날부터 오늘까지 읽어 구매와 함께 보낸다. 지난 기간의 구매만 읽을 때도 오늘까지의 취소를 읽는다.

## 거래 적기

- 여러 화면에 겹쳐 보이는 같은 줄은 한 번만 넣는다. `rowIndex`는 요청 안에서 겹치지 않게 1부터 매긴다.
- 승인 줄이 취소 상태로 보이면 `cancellation` 한 줄로 보낸다. 카드 대금 출금은 `card_bill`이다.
- `date`는 한국 날짜다. 취소는 취소한 날이고, 화면에 승인일만 있으면 승인일이다.
- `amount`는 화면의 원화 금액이며 취소도 양수다. 해외 결제는 `foreignAmount`에 현지 금액도 적는다. 원화가 보이지 않으면 `amount: null`로 보내고 환율로 계산하지 않는다.
- 할부는 총액과 `installmentMonths`를 보낸다. 첫 결제 월이 화면에 있으면 `firstPaymentMonth`에 적는다.
- 카테고리는 거래 내용으로 `list_categories`의 지출 카테고리에서 고르고, 정하지 못하면 생략한다. 결제수단은 `list_payment_methods`에 비슷한 이름이 있으면 그 이름을 쓴다.
- 숫자나 날짜를 확실히 읽지 못한 줄은 `uncertain: true`로 보낸다. 화면에 없는 값은 지어내지 않고 생략한다.

## 나눠 보내기

한 요청은 100건, 도구 인자는 16KB까지다. 40건을 넘으면 나눈다.

1. 날짜 단위로 나눠 이른 날짜부터 보낸다. 한 날짜의 줄은 한 요청에 모두 담는다. 요청 하나는 이어진 날짜의 구간이다.
2. 승인번호가 같은 구매와 전액 취소가 다른 날짜에 있으면 구매일부터 취소일까지 모든 날짜를 한 요청에 담는다. 이때는 40건을 넘어도 된다. 사이 날짜를 빼거나 취소 줄만 옮기지 않는다.
3. 그 구간이 100건이나 16KB를 넘으면 묶지 않고 날짜 순서대로 보낸다. 구매가 먼저 저장되고 뒤 요청이 삭제할지 묻게 한다.
4. 앞 요청의 `possibleMatches`에 답을 받아 처리한 뒤 다음 요청을 보낸다. 미리보기만 할 때도 답을 받은 뒤 다음 구간을 본다.

요청이 실패하면 뒤 구간을 먼저 보내지 않는다.

## 등록

새 거래와 기존 기록에 연결하는 일은 묻지 않고 바로 `submit_card_transactions`로 등록한다. 사용자가 먼저 보겠다고 할 때만 `preview_card_transactions`를 부른다.

결과를 이 순서로 한 번에 보여 준다.

1. `newTransactions`: 넣은 지출과 할부의 건수와 합계. `categoryDefaulted`가 `true`면 기본 카테고리로 넣었다고 알린다. 할부는 할부 목록에만 있고 지출과 예산에는 들어가지 않으며, 첫 결제 월이 화면에 없었으면 `firstPaymentMonth`로 넣었다고 알린다.
2. `alreadyRegistered`: 이미 있던 건수. `matchedBy`가 `linked`면 어느 기록에 연결했는지 보여 준다. 같은 날 같은 가게의 같은 금액이 취소로도 나왔으면, 취소한 뒤 다시 산 거래를 구별하지 못했을 수 있다고 취소와 함께 알린다.
3. `skipped`: 뺀 줄과 이유. `card_bill`은 카드 대금, `uncertain_reading`은 확실히 읽지 못함, `krw_amount_missing`은 원화 금액 없음, `duplicate_row`는 같은 줄이 겹침이다.
4. `newPaymentMethods`: 새로 만든 결제수단.
5. `possibleMatches`와 `cancellations`: 아래 표에 따라 물을 것을 모아 마지막에 한 번에 묻는다.

연결한 거래가 다른 구매라고 하면 `create_expense`로 등록한다. 거래 번호가 이미 저장돼 `resolutions`로는 바꿀 수 없다.
이미 있음으로 나온 거래의 `record.deleted`가 `true`면 사용자가 지운 기록이다. 되살아나지 않으며, 다시 필요하다고 하면 `create_expense`로 등록한다.

## 애매한 거래

거래와 `candidates`를 함께 보여 주고 같은 구매인지 묻는다.

| `reason` | 물을 것 |
| --- | --- |
| `several_records`, `several_transactions` | 어느 기록과 같은 구매인가 |
| `amount_differs`, `merchant_differs`, `card_differs` | 금액, 가맹점, 카드가 다른데 같은 구매인가 |
| `installment_as_expense` | 이미 적은 지출이 이 할부인가 |
| `repeated_row` | 같은 줄이 두 번 읽힌 것인가, 두 번 산 것인가 |
| `recurring_scheduled` | `scheduled`의 정기 지출인가 |
| `resolution_failed` | 고른 기록을 쓸 수 없다. 다시 고르게 한다 |

답을 받으면 처음 보낸 `transactions` 전체에 `resolutions`를 더해 다시 보낸다. 답하지 않은 거래는 빼 두고 추측하지 않는다.

- 다른 구매면 `action: "create"`, 같은 구매면 `action: "link"`와 후보의 `recordType`, `recordUuid`(후보의 `uuid`)다. 두 결제를 합쳐 적은 지출이면 두 줄을 같은 기록에 연결한다.
- `transactionNumber`는 결과의 값을 그대로, `confirmed: true`는 답한 거래에만 보낸다.
- `recurring_scheduled`에서 그 정기 지출이 맞으면 답을 보내지 않는다. 정기 지출이 기록된 뒤 다시 가져오면 연결된다고 알린다. `awaitingConfirmation`이 `true`면 [고정비 납부 절차](../SKILL.md#고정비-납부)에 따라 구매한 금액과 날짜로 먼저 기록하고 같은 `transactions`를 다시 보낸다.
- `candidates`가 빈 `repeated_row`를 같은 구매라고 하면 그 줄만 뺀다. 거래 번호가 바뀔 수 있으므로 `preview_card_transactions`로 번호를 다시 받은 뒤 나머지 답을 보낸다. 후보가 있으면 줄을 빼지 않고 `link`로 답한다.

## 취소

등록 도구는 취소 때문에 기록을 지우거나 고치지 않는다. `status`에 따라 처리한다.

| `status` | 할 일 |
| --- | --- |
| `already_handled` | 없음 |
| `not_recorded` | 가계부에 원래 구매가 없다. 묻지 않는다 |
| `purchase_pending` | 원래 구매의 답을 먼저 받아 전체를 다시 보낸다. `close`를 보내지 않는다 |
| `confirm_original` | 후보를 보여 주고 어느 기록의 취소인지 묻는다. 고른 기록에서 삭제와 환급 가운데 맞는 것을 확인받는다 |
| `confirm_delete` | 지출을 지울지 묻는다 |
| `confirm_refund` | 환급으로 적을지 묻는다 |

처리와 끝냄은 이 순서로 한다.

1. 삭제는 [수정과 삭제 절차](../SKILL.md#수정과-삭제)대로 다시 조회해 확인받고 `delete_expense`를 한 건씩 부른다.
2. 환급은 `get_expense`로 다시 조회해 확인받고 `update_expense`에 `refundAmount`와 `refundedOn`(취소일, 여러 건이면 늦은 날)을 보낸다. `refundAmount`는 지금 환급액에, 사용자가 이번에 확인했고 아직 들어가지 않은 취소의 `amount`만 더한 값이다. `cancelTotal`을 그대로 더하지 않는다. 지금 환급액이 0보다 크면 취소마다 이미 들어간 금액인지 묻고, 이미 들어갔으면 `close`만 보낸다.
3. 할부는 웹에서 지우거나 고치도록 안내한다. 사용자가 마쳤다고 하면 다음으로 간다.
4. 삭제나 환급이 성공한 뒤에 같은 `transactions`와 `action: "close"`를 보낸다. 지우거나 고친 기록을 `recordType`, `recordUuid`에 넣는다. 부분 취소 여러 건 때문에 지출을 지웠으면 그 취소마다 보낸다.

삭제나 환급이 실패했거나 결과를 모르면 `close`를 보내지 않는다. 기록을 다시 조회해 바뀐 것을 확인한 뒤 보낸다.

- 사용자가 이미 처리했다고 하거나 그대로 두라고 하면 바꾸지 않고 `close`를 보낸다. 어느 기록인지 알면 그 기록을 넣는다.
- 후보의 취소가 아니라고 하거나 모르겠다고 하면 `recordType`과 `recordUuid` 없이 `close`를 보낸다. 후보가 하나여도 같다.
- 사용자가 답하지 않은 취소에는 보내지 않는다. `not_recorded`에는 방금 지우거나 환급한 기록이 있을 때만 그 기록을 넣어 보낸다.
- 요청을 나눴고 앞 기간의 요청이 실패했거나 아직 보내지 않았으면 보내지 않는다. 원래 구매가 아직 들어가지 않았을 수 있다.

## 실패

| 오류 | 할 일 |
| --- | --- |
| `ACCOUNTBOOK_OUTCOME_UNKNOWN` | 저장됐는지 모른다. 내역을 조회해 고르지 말고 같은 입력을 그대로 다시 보낸다. 두 번 저장되지 않는다 |
| `ACCOUNTBOOK_CARD_TRANSACTION_CONFLICT` | 저장되지 않았다. 같은 입력을 그대로 다시 보낸다 |
| `ACCOUNTBOOK_NETWORK`, `ACCOUNTBOOK_UNAVAILABLE`, `ACCOUNTBOOK_INVALID_RESPONSE` | 저장하기 전의 조회나 미리보기가 실패했다. 저장한 것이 없으므로 `message`가 내역을 조회하라고 해도 잠시 뒤 다시 부른다 |
| `ACCOUNTBOOK_INVALID_INPUT`, `ACCOUNTBOOK_BAD_REQUEST` | 요청 전체가 저장되지 않았다. `message`가 알리는 칸을 화면에서 다시 읽어 고친다 |

다시 보내도 실패하면 등록 결과를 확인하지 못했다고 알리고, 다음에 같은 기간을 다시 가져오면 된다고 안내한다.
