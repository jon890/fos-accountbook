# 카드 거래 가져오기 기술 설계

[스펙](spec.md)의 대조와 저장을 백엔드가 한 트랜잭션에서 한다. 플러그인은 입력을 검사해 전달하고, 카드사 화면을 읽는 일은 비서가 맡는다.

## 요구사항 연결

| ID | 해결 방법 |
| --- | --- |
| REQ1 | 미리보기와 등록 API 가 같은 분류 코드를 쓴다. 등록만 결과를 저장한다 |
| REQ2 | 거래 번호와 연결한 기록을 새 테이블에 저장하고 가족 안에서 유일하게 둔다. 지출을 지워도 번호는 남는다 |
| REQ3 | 카드 거래가 연결되지 않은 지출을 금액과 날짜로 찾아 연결한다. 지출 행은 고치지 않는다 |
| REQ4 | 애매한 거래는 이유와 후보를 주고, 사용자의 답을 `resolutions` 로 받는다 |
| REQ5 | 할부 개월이 2 이상이면 `installment` 모듈에 저장하고, 대금 출금은 제외로 준다 |
| REQ6 | 취소의 원래 기록을 찾아 권할 동작만 준다 |
| REQ7 | 금액은 원화만 받고 현지 금액은 설명과 거래 번호에 쓴다 |
| REQ8 | 카드 구분값을 네 글자 형식으로만 받는다 |

## 책임과 경계

- 새 백엔드 모듈 `cardimport`: 거래 번호 만들기, 분류, 등록의 트랜잭션과 `card_transactions` 테이블을 맡는다. 분류는 불러온 기록과 입력만 받는 순수한 클래스로 두어 DB 없이 테스트한다.
- `expense`, `installment`: 대조에 쓸 기록 조회와 가져오기용 저장을 서비스로 제공한다. 두 모듈의 테이블, 기존 API, 응답은 바꾸지 않는다.
- `recurring`: 앞으로 자동으로 만들어질 정기 지출의 이름, 금액, 예정일을 준다. 예정일 계산은 이 모듈에만 둔다.
- `paymentmethod`: 이름으로 결제수단을 찾거나 만든다([설계](../payment-method/design.md)).
- 플러그인: 카테고리 이름을 UUID 로 바꾸고 입력을 전달한다. 분류하지 않는다.
- 웹: 바꾸지 않는다. 가져온 지출과 할부는 다른 기록과 똑같이 보인다.

## 인터페이스와 데이터

### 저장

마이그레이션 하나로 `card_transactions` 를 만든다. 기존 테이블은 고치지 않는다. 버전은 구현할 때 `main` 의 마지막 버전보다 뒤로 정한다. 문자 집합은 `utf8mb4_unicode_ci` 다.

| 칸 | 내용 |
| --- | --- |
| `id`, `uuid`, `family_uuid`, `user_uuid`, `created_at` | 기본 칸. `user_uuid` 는 가져온 사람이다 |
| `transaction_number VARCHAR(100)` | 거래 번호. 유일 키 `(family_uuid, transaction_number)` |
| `card_company VARCHAR(20)`, `approval_number VARCHAR(12) NULL`, `card_ref CHAR(4) NULL` | 화면에서 읽은 값 |
| `transaction_date DATE`, `transaction_time TIME NULL` | 승인일과 시각. 인덱스 `(family_uuid, transaction_date)` |
| `amount DECIMAL(12,2)`, `foreign_currency CHAR(3) NULL`, `foreign_amount DECIMAL(15,3) NULL` | 원화 금액과 현지 금액 |
| `merchant VARCHAR(200)` | 화면의 가맹점 이름 |
| `record_type VARCHAR(20)`, `record_uuid VARCHAR(36)` | 연결한 지출(`EXPENSE`)이나 할부(`INSTALLMENT`). 인덱스 `(record_type, record_uuid)`, 외래 키는 없다 |
| `created_record BOOLEAN` | 가져오기가 그 기록을 새로 만들었으면 참, 있던 기록에 연결했으면 거짓 |
| `other_reading BOOLEAN` | 이미 저장된 거래를 다르게 읽어 더한 행이면 참. 연결된 금액을 더할 때 뺀다 |

- 한 지출에 여러 행을 연결할 수 있다. 두 결제를 합쳐 적은 지출이나 같은 거래를 두 화면에서 읽은 경우다.
- 사용자가 지출의 메모, 금액, 날짜를 고쳐도 이 테이블의 값은 처음 읽은 그대로다. 다시 가져올 때는 이 값과 비교한다.
- 취소, 제외, 같은 구매로 보임은 저장하지 않는다.

### 거래 번호

백엔드가 만든다. 플러그인과 비서는 받은 값을 그대로 돌려주기만 한다.

| 종류 | 형식 | 예 |
| --- | --- | --- |
| 승인번호 있음 | `A:카드사:승인번호:승인일:카드` | `A:lotte:12345678:2026-12-24:1234` |
| 승인번호 없음 | `N:카드사:날짜:시각:금액:카드:가맹점:순번` | `N:lotte:2026-12-24:1312:KRW4500:1234:3f9a1c2b7d10:1` |

- 시각은 `HHmm` 이다. 없는 시각과 카드는 `-` 로 쓴다.
- 금액은 원화면 `KRW` 와 정수, 해외 결제면 통화와 현지 금액(`USD12.34`, 끝의 0 은 뺀다)이다. 원화 환산액은 나중에 달라질 수 있다.
- 가맹점은 정리한 이름의 SHA-256 앞 12자리다. 정리는 NFKC, 소문자, `(주)` 와 `주식회사` 빼기, 글자와 숫자만 남기기 순서다. 남는 글자가 없으면 빈 문자열로 계산한다.
- 순번은 한 요청의 `purchase` 가운데 앞의 값이 모두 같은 줄을 `rowIndex` 순으로 센 값이고 1부터다.
- 영문 승인번호는 대문자로 바꾼다.

### API

두 경로 모두 `POST` 이고 연동 토큰의 허용 목록에 더한다. 활성 가족 구성원만 부를 수 있다.

- `/api/v1/families/{familyUuid}/card-transactions/preview`
- `/api/v1/families/{familyUuid}/card-transactions`

MCP 도구는 `preview_card_transactions`(`READ`, 승인 없음)와 `submit_card_transactions`(`WRITE`, `required`, `outbound: false`, `grant: false`)다. 두 도구의 입력은 같고 `resolutions` 는 등록 도구만 받는다.

```json
{
  "familyUuid": "00000000-0000-4000-8000-000000000001",
  "cardCompany": "lotte",
  "transactions": [
    {
      "rowIndex": 1,
      "kind": "purchase",
      "approvalNumber": "12345678",
      "date": "2026-12-24",
      "time": "13:12",
      "amount": 4500,
      "foreignAmount": null,
      "merchant": "예시카페",
      "cardRef": "1234",
      "installmentMonths": null,
      "firstPaymentMonth": null,
      "categoryName": "카페",
      "paymentMethodName": "생활비 카드",
      "uncertain": false
    }
  ],
  "resolutions": [
    {
      "transactionNumber": "A:lotte:12345678:2026-12-24:1234",
      "action": "link",
      "recordType": "expense",
      "recordUuid": "00000000-0000-4000-8000-000000000010",
      "confirmed": true
    }
  ]
}
```

| 칸 | 규칙 |
| --- | --- |
| `cardCompany` | `lotte`, `shinhan`, `samsung`, `hyundai`, `kb`, `hana`, `woori`, `bc`, `nh`, `ibk`, `kakaobank`, `tossbank`, `kbank`. 다른 값은 거절한다 |
| `transactions` | 1~100건. `rowIndex` 는 요청 안에서 유일한 양의 정수. 한 날짜의 줄은 한 요청에 모두 담는다. 나누면 순번을 바르게 셀 수 없다 |
| `kind` | `purchase`, `cancellation`, `card_bill`. 승인 줄이 취소 상태로 보이면 `cancellation` 하나로 보낸다 |
| `approvalNumber` | 영문과 숫자 4~12자. 없으면 `null` |
| `date`, `time` | 한국 시간. 취소는 취소한 날. 오늘보다 뒤면 거절한다. `time` 은 `HH:mm`, 없으면 `null` |
| `amount` | 양의 정수 원화, 최대 9,999,999,999. 취소도 양수로 보낸다. 화면에 원화가 없으면 `null` |
| `foreignAmount` | `{ "currency": "USD", "amount": 12.34 }`. 통화는 대문자 세 글자, 금액은 양수, 최대 9,999,999,999.999. 국내 결제는 `null` |
| `merchant` | 1~200자 |
| `cardRef` | 화면에 보이는 카드 번호 끝 네 자리. 가려진 자리는 `*`. 형식은 `^[0-9*]{4}$`, 안 보이면 `null` |
| `installmentMonths` | 2~60. 일시불은 `null` |
| `firstPaymentMonth` | `YYYY-MM`. 할부에만 쓴다 |
| `categoryName` | 지출 카테고리 이름. 없거나 찾지 못하면 기본 지출 카테고리로 넣고 `categoryDefaulted: true` 를 준다 |
| `paymentMethodName` | 1~50자. 할부에서는 무시한다 |
| `uncertain` | 숫자나 날짜를 확실히 읽지 못했으면 `true`. 저장하지 않는다 |

`familyUuid`, `rowIndex`, `kind`, `date`, `amount`, `merchant` 밖의 거래 칸은 생략하면 `null` 이나 `false` 다. `familyUuid` 를 생략하면 다른 도구와 같은 규칙으로 가족을 고른다. REST 요청은 `familyUuid` 를 경로로 받고 `categoryName` 대신 `categoryUuid`(없으면 `null`)를 받는다. 나머지는 같다. 칸의 규칙을 어기면 요청 전체를 400 으로 거절한다.

`resolutions` 의 `action` 은 `create`(새 구매다)나 `link`(이 기록과 같은 구매다)다. `recordType` 과 `recordUuid` 는 `link` 에만 쓴다. `confirmed: true` 는 사용자가 답했다는 뜻이고 필수다. 답을 보낼 때도 처음 보낸 `transactions` 전체를 다시 보낸다. 요청에 없는 거래 번호의 답이 있으면 400 이다.

결과의 꼴은 두 도구가 같다. 아래는 `resolutions` 없이 다섯 줄을 보낸 등록 결과이며, 위의 요청 예시와 이어지지 않는다. 미리보기에서는 `applied` 가 `false` 이고 새 거래의 `uuid` 가 `null` 이다.

```json
{
  "familyUuid": "00000000-0000-4000-8000-000000000001",
  "applied": true,
  "newTransactions": [
    {
      "rowIndex": 1,
      "transactionNumber": "A:lotte:12345678:2026-12-24:1234",
      "date": "2026-12-24",
      "amount": 4500,
      "merchant": "예시카페",
      "recordType": "expense",
      "uuid": "00000000-0000-4000-8000-000000000011",
      "categoryName": "카페",
      "categoryDefaulted": false,
      "paymentMethodName": "생활비 카드",
      "firstPaymentMonth": null
    }
  ],
  "alreadyRegistered": [
    {
      "rowIndex": 2,
      "transactionNumber": "A:lotte:22223333:2026-12-23:1234",
      "date": "2026-12-23",
      "amount": 12000,
      "merchant": "예시마트",
      "matchedBy": "linked",
      "record": {
        "recordType": "expense",
        "uuid": "00000000-0000-4000-8000-000000000012",
        "date": "2026-12-22",
        "amount": 12000,
        "startMonth": null,
        "description": "저녁 장보기",
        "refundAmount": 0,
        "netAmount": 12000,
        "deleted": false
      }
    }
  ],
  "possibleMatches": [
    {
      "rowIndex": 3,
      "transactionNumber": "A:lotte:44445555:2026-12-23:1234",
      "date": "2026-12-23",
      "amount": 17000,
      "merchant": "예시구독",
      "reason": "recurring_scheduled",
      "candidates": [],
      "scheduled": { "name": "예시구독", "date": "2026-12-24", "amount": 17000, "awaitingConfirmation": false }
    }
  ],
  "cancellations": [
    {
      "rowIndex": 4,
      "date": "2026-12-24",
      "amount": 30000,
      "merchant": "예시몰",
      "status": "confirm_refund",
      "cancelTotal": 30000,
      "candidates": [
        {
          "recordType": "expense",
          "uuid": "00000000-0000-4000-8000-000000000013",
          "date": "2026-12-20",
          "amount": 50000,
          "startMonth": null,
          "description": "예시몰",
          "refundAmount": 0,
          "netAmount": 50000,
          "deleted": false
        }
      ]
    }
  ],
  "skipped": [
    { "rowIndex": 5, "date": "2026-12-24", "amount": 800000, "merchant": "카드 대금", "reason": "card_bill" }
  ],
  "newPaymentMethods": ["생활비 카드"]
}
```

모든 줄은 앞의 다섯 목록 가운데 한 곳에만 나온다. 목록은 `rowIndex` 순이다. `newPaymentMethods` 는 새로 만든(미리보기에서는 만들) 결제수단 이름이다.

`record` 와 `candidates` 의 항목은 모양이 같다. 할부면 `date` 는 `null`, `startMonth` 는 첫 결제 월, `amount` 는 총액, `description` 은 이름, `refundAmount` 는 0, `netAmount` 는 총액이다. `scheduled` 는 `recurring_scheduled` 에서만 쓰고 그 밖에는 `null` 이다.

### 분류

아래에서 "연결된 기록" 은 `card_transactions` 행이 하나라도 가리키는 지출이나 할부다. 날짜는 시각을 뺀 날짜로 비교하고, 지출 금액은 실부담액(`netAmount`)이 아니라 결제 금액(`amount`)이다. 환급을 적은 지출도 카드 승인 금액과 맞는다. "이름이 비슷하다" 는 정리한 두 이름이 같거나, 둘 다 두 글자 이상이고 한쪽이 다른 쪽을 포함한다는 뜻이다.

구매는 순서마다 모든 줄을 본 뒤 다음 순서로 넘어가고, 처음 맞은 결과로 끝난다. 그래서 줄의 순서가 결과를 바꾸지 않는다. 취소 줄은 1번만 함께 보고 나머지는 "취소" 를 따른다.

| 순서 | 조건 | 결과 |
| --- | --- | --- |
| 1 | `card_bill`, `uncertain`, 원화 금액 없음. 카드사, 승인번호, 승인일이 같고 카드가 맞는 구매는 하나만 남긴다 | `skipped`: `card_bill`, `uncertain_reading`, `krw_amount_missing`, `duplicate_row` |
| 2 | 저장된 카드 거래와 번호가 같다. 연결한 기록을 지웠어도 같다 | `alreadyRegistered`: `transaction_number` |
| 3 | `resolutions` 에 답이 있다 | `create` 는 `newTransactions`, `link` 는 `alreadyRegistered`: `linked`. 쓸 수 없는 답이면 `possibleMatches`: `resolution_failed` |
| 4 | 저장된 카드 거래를 다르게 읽은 것으로 보인다 | 아래 "다르게 읽은 거래" |
| 5 | 순번이 2 이상이거나, 같은 요청의 다른 구매를 다르게 읽은 줄로 보인다 | `possibleMatches`: `repeated_row` |
| 6 | 연결되지 않은 활성 지출 가운데 금액이 같고 날짜가 하루 이내인 것이 있다 | 하나뿐이고 이 순서까지 온 다른 줄의 후보가 아니면 `alreadyRegistered`: `linked`. 여럿이면 `possibleMatches`: `several_records`, 다른 줄과 겹치면 `several_transactions` |
| 7 | 연결할 금액이 남은 활성 지출 가운데 날짜가 하루 이내이고 이름이 비슷하며 금액이 다른 것이 있다 | `possibleMatches`: `amount_differs` |
| 8 | 앞으로 만들어질 정기 지출의 예정일이 구매일과 하루 이내이고, 금액이 같거나 이름이 비슷하다 | `possibleMatches`: `recurring_scheduled` |
| 9 | 같은 요청에 이 구매의 전액 취소가 있다 | 구매와 취소를 모두 `cancellations`: `not_recorded` 로 준다 |
| 10 | 그 밖 | `newTransactions` |

- 1번의 중복에서는 카드 숫자가 더 많이 보이는 줄을 남기고, 같으면 `rowIndex` 가 작은 줄을 남긴다.
- 5번의 "같은 요청의 다른 구매" 는 둘 가운데 하나만 승인번호가 있고, 아래 "다르게 읽은 거래" 2번의 카드사, 날짜, 금액, 카드, 시각 조건이 맞으며 이름이 비슷한 구매다. 승인번호 없는 줄을 묻는다. 그 줄이 앞 순서에서 끝났고 승인번호 있는 줄이 남았으면 그 줄을 묻는다. 후보에는 이미 저장된 기록만 넣는다.
- 6번은 이 요청의 3번에서 연결한 기록을 후보에서 뺀다. 3번에서 연결한 줄도 "다른 줄" 로 세지 않는다.
- 7번의 "연결할 금액이 남은 지출" 은 연결되지 않은 지출과, 사용자가 적었거나 정기 지출이 만든 지출 가운데 연결된 금액의 합이 지출 금액보다 작은 것이다. 합에는 이 요청의 3번, 4번, 6번에서 연결한 줄을 넣고 `other_reading` 행은 뺀다. 두 결제를 합쳐 적은 지출에 한 줄만 연결했을 때 나머지 줄이 새 지출이 되지 않게 한다.
- `link` 의 대상은 같은 가족의 활성 기록이다. 이미 연결된 기록이어도 되고, 여러 줄을 한 기록에 연결해도 된다. 지출 구매는 지출에, 할부 구매는 지출이나 할부에 연결한다.
- 8번은 정기 지출 생성이 지금 규칙대로 그날에만 돌므로 예정일이 오늘이거나 뒤이고 그 달에 아직 만들지 않은 것만 본다. 고정비 주기 기능(#575)은 놓친 날의 보충과 확인 대기를 더한다. 두 기능 가운데 나중에 머지하는 PR 이 `recurring` 의 이 조회에 두 경우를 더한다. 확인 대기 항목은 예정일과 관계없이 이름이 비슷하면 후보로 보고 `awaitingConfirmation: true` 로 준다. 그 기능이 없으면 이 값은 늘 `false` 다.
- 9번의 "이 구매의 전액 취소" 는 카드사가 같고 카드가 맞으며 취소일이 구매일보다 이르지 않고 금액이 같은 취소다. 둘 다 승인번호가 있으면 번호가 같아야 하고, 아니면 이름이 비슷해야 한다. 취소 하나는 구매 하나와만 짝이 되고, 구매일이 취소일에 가장 가까운 것부터 짝짓는다.

**할부 구매**는 6번과 7번 대신 다음을 따르고 8번은 건너뛴다. 연결되지 않은 활성 할부 가운데 총액과 개월 수가 같고 첫 결제 월이 승인한 달부터 두 달 뒤 사이인 것이 하나면 `linked`, 여럿이면 `several_records`, 여러 줄이 같은 할부를 가리키면 `several_transactions` 다. 맞는 할부가 없고 6번 조건의 지출이 있으면 `possibleMatches`: `installment_as_expense` 로 묻는다.

**다르게 읽은 거래**: 저장된 카드 거래의 값과 비교한다. 이 요청의 2번에서 짝지어진 행과, 그 행과 기록, 카드사, 날짜, 금액이 모두 같은 행은 뺀다. 카드는 한쪽이 없거나, 네 자리를 하나씩 비교해 같으면(`*` 는 아무 숫자와 같다) 맞는다고 본다.

1. 양쪽에 승인번호가 있으면 카드사, 승인번호, 승인일이 모두 같을 때만 본다. 카드가 맞으면 `alreadyRegistered`: `other_reading`, 아니면 `possibleMatches`: `card_differs` 다. 셋 가운데 하나라도 다르면 다른 거래다.
2. 한쪽이라도 승인번호가 없으면 카드사, 날짜, 금액이 같고 카드가 맞는 행을 찾는다. 금액은 둘 다 해외 결제면 통화와 현지 금액으로, 아니면 원화로 비교한다. 한쪽만 해외 결제이고 원화만 다르며 이름이 비슷하면 `amount_differs` 로 묻는다. 두 시각을 모두 알고 서로 다르면 다른 거래다. 새 줄에 승인번호가 있고, 그 행의 기록에 카드사, 날짜, 금액이 같으면서 승인번호가 다른 행이 이미 연결돼 있어도 다른 거래다.
   - 맞는 행은 기록별로 묶어 센다. 이름이 비슷한 기록이 하나뿐이고 다른 줄이 그 기록을 가리키지 않으면 `other_reading` 이다. 여럿이거나 겹치면 `several_records` 로 묻는다.
   - 하나뿐이어도 그 기록에 카드사, 날짜, 금액이 같고 시각이 새 줄과 다른 행이 있으면 `several_records` 로 묻는다. 같은 가게에서 두 번 샀을 수 있다.
   - 이름이 비슷한 기록이 없으면 `merchant_differs` 로 묻는다.

`linked` 와 `other_reading` 은 새 거래 번호의 행을 더해 같은 기록에 연결한다. 그래서 다음에는 2번에서 바로 알아본다. 이 순서에서 묻는 이유의 후보는 그 행이 연결한 기록이다.

### 저장할 값

- 지출: 날짜와 시각(시각이 없으면 12:00:00), 원화 금액, 카테고리, 결제수단. 설명은 가맹점이고 해외 결제면 뒤에 ` (USD 12.34)` 를 붙인다. 작성자는 부른 사용자다.
- 할부: 이름은 가맹점 앞 50자, 총액, 개월 수, 첫 결제 월(없으면 승인한 달의 다음 달). 메모는 비운다.
- 연결만 한 기록: 아무 값도 바꾸지 않는다. 결제수단이 비어 있어도 채우지 않는다.
- 결제수단은 새 지출로 저장하는 줄의 것만 만든다.

### 취소

구매를 모두 분류한 뒤 처리한다. 저장하는 것은 없고 `status` 로 다음 동작을 알린다. 원래 기록은 다음 순서로 찾는다.

1. 카드사와 승인번호가 같고 카드가 맞으며 승인일이 취소일보다 늦지 않은 카드 거래 가운데 가장 최근 것의 기록. 지운 기록도 본다.
2. 없으면 둘 가운데 하나라도 승인번호가 없고, 카드사와 금액이 같고 카드가 맞으며 이름이 비슷하고 승인일이 취소일 전 90일 안인 카드 거래의 기록. 지운 기록도 본다.
3. 없으면 이름이 비슷하고 금액이 취소액 이상인 활성 기록. 지출은 날짜가 취소일 전 90일 안, 할부는 첫 결제 월이 취소한 달의 석 달 전부터 두 달 뒤 사이인 것을 본다.

이 요청에서 저장하는 구매도 함께 찾는다. 미리보기에서는 그 기록의 `uuid` 가 `null` 이다. 이 요청의 `possibleMatches` 에 있는 구매는 1번과 2번의 조건으로 먼저 비교하고, 맞으면 다른 기록을 찾지 않고 `purchase_pending` 으로 준다. 3번에서 찾은 기록의 카드 거래와 취소에 서로 다른 승인번호가 있으면 하나뿐이어도 `confirm_original` 이다.

상태는 위에서부터 처음 맞는 것이다.

| `status` | 조건 | 비서가 할 일 |
| --- | --- | --- |
| `purchase_pending` | 취소의 원래 구매가 아직 답을 기다린다 | 구매에 대한 답을 먼저 받고 전체를 다시 보낸다 |
| `not_recorded` | 후보가 없거나 분류 9번이다 | 없음 |
| `confirm_original` | 후보가 여럿이거나 승인번호가 다르다 | 어느 기록의 취소인지 묻는다 |
| `already_handled` | 기록이 삭제됐거나 적힌 환급액이 결제 금액과 같다 | 없음 |
| `confirm_delete` | 취소 합계가 기록 금액 이상이다 | 확인받고 `delete_expense` 를 부른다. 할부면 웹에서 지우라고 안내한다 |
| `confirm_refund` | 그 밖 | 확인받고 환급액을 적는다. 할부면 웹에서 고치라고 안내한다 |

`cancelTotal` 은 이 요청에서 같은 기록을 가리키는 취소 금액의 합이다. 환급은 [환급액 기능 #571](https://github.com/jon890/fos-accountbook/issues/571)의 설계(`docs/features/expense-reimbursement/design.md`)대로 `update_expense` 의 `refundAmount` 에 받은 총액을, `refundedOn` 에 취소일을 적는다. 후보의 `refundAmount` 가 0 보다 크면 비서가 이번 취소가 이미 들어간 금액인지 묻고, 아니면 더한 값을 적는다. 금액만 보고 처리됐다고 판단하지 않는다. 부분 취소를 다시 읽으면 다시 알린다.

### 플러그인의 확인 절차

- 새 거래의 등록과 기존 기록에 연결하는 일은 사용자가 이 대화에서 가져오기를 시작했으면 묻지 않고 등록한다. 미리보기는 필수가 아니다. 사용자가 먼저 보겠다고 하면 부른다.
- `possibleMatches` 는 등록 결과를 보여 준 뒤 한 번에 묻고, 답을 `resolutions` 로 다시 보낸다. 사용자가 답하지 않은 것을 추측해 보내지 않는다. `recurring_scheduled` 는 기록된 뒤 다시 가져오면 연결된다고 알린다. `awaitingConfirmation` 이 참이면 고정비 주기 기능의 확인 도구로 먼저 기록한다.
- 자동으로 연결한 거래가 다른 구매라고 사용자가 말하면 `create_expense` 로 등록한다. 거래 번호는 이미 저장돼 있어 `resolutions` 로 바꿀 수 없다.
- 취소의 삭제와 환급은 기존 도구의 `confirmed: true` 절차를 따른다.
- 예약 작업에서는 부르지 않는다. 도구 설명에 적고, 미리 허락해 두는 대상에서도 뺀다(`grant: false`).
- 여러 화면에 겹쳐 보이는 같은 줄은 비서가 한 번만 보낸다. 취소가 늦게 보일 수 있으므로 읽은 기간의 취소도 함께 보낸다.

토스 화면 가져오기의 확인 절차는 바꾸지 않는다. 토스로 먼저 넣은 지출은 분류 6번으로 연결된다. 카드로 먼저 넣고 토스로 다시 가져오면 설명이 달라 새 거래로 보일 수 있어, 지금처럼 사용자가 미리보기에서 확인한다.

## 실패와 일관성

- 등록은 요청 하나가 한 트랜잭션이다. 한 건이라도 저장에 실패하면 모두 되돌린다.
- 가족 잠금(`ExpenseHistoryClock.beginWrite`)을 트랜잭션의 첫 DB 조회로 두고, 그 뒤에 권한을 확인하고 대조할 값을 읽는다. 먼저 조회하면 잠금을 기다리는 동안 커밋된 값을 보지 못한다. [RecurringIncomeService](../../../backend/src/main/java/com/bifos/accountbook/recurring/application/service/RecurringIncomeService.java)의 `lockFamilyForMember` 와 같은 순서다. 권한 검사 애스펙트(`@ValidateFamilyAccess`)는 순서를 보장하지 않으므로 등록에는 쓰지 않는다.
- 동시에 두 번 부르면 뒤 요청이 앞 요청의 저장을 보고 `alreadyRegistered` 로 준다. 유일 키는 마지막 방어다. 걸리면 전체를 되돌리고 409 `CARD_TRANSACTION_CONFLICT` 를 준다. 플러그인은 이 오류에 같은 입력으로 다시 부르라고 안내한다.
- 할부의 기존 수정과 삭제는 가족을 잠그지 않는다. 가져오기가 할부 행을 고치지 않으므로 값을 덮어쓰지 않는다. 대조한 직후 지워진 할부에 연결될 수 있지만 다음부터 삭제한 기록으로 보인다.
- 카테고리는 잠근 뒤 캐시가 아니라 DB 에서 활성 상태와 종류를 확인한다. 그 사이 삭제됐으면 기본 지출 카테고리를 쓴다.
- 미리보기는 잠그지 않고 저장하지 않는다. 결제수단도 만들지 않는다.
- 새 지출의 환급액은 0 이다. 새 지출마다 기존 지출 등록 이벤트를 내 예산 알림을 확인한다. 연결만 한 지출은 내지 않는다.
- 응답을 받지 못하면 플러그인은 `ACCOUNTBOOK_OUTCOME_UNKNOWN` 을 준다. 같은 입력을 다시 보내면 저장된 거래는 `alreadyRegistered` 가 된다. 이 도구는 다시 보내도 된다고 도구 설명에 적는다.
- 미리보기는 `POST` 지만 조회다. 플러그인 클라이언트에 조회 표시를 더해 실패를 결과 불명으로 알리지 않는다.
- 로그에는 가족 UUID 와 분류별 건수만 남긴다. 거래 번호, 가맹점, 금액은 남기지 않는다.

되돌리는 방법:

1. 플러그인을 이전 버전으로 되돌리면 새 등록이 멈춘다. 저장된 기록은 그대로 쓸 수 있다.
2. 백엔드를 이전 버전으로 되돌려도 된다. 이전 코드는 새 테이블을 읽지 않는다. 테이블은 남긴다. 번호를 남겨야 다시 배포한 뒤에도 중복을 막는다.
3. 잘못 넣은 지출은 `created_record` 가 참인 행으로 찾아 기존 삭제 기능으로 지운다. 거짓인 행의 지출은 바뀐 적이 없다. 잘못 연결했으면 그 `card_transactions` 행만 지우면 다음 가져오기에서 다시 분류한다.

## 검증 전략

| 대상 | 확인할 것 |
| --- | --- |
| 분류 단위 테스트 | 분류표의 순서마다 한 경우 이상, 할부, 다르게 읽은 거래, 취소 상태. 입력 줄의 순서를 바꿔도 결과가 같다(REQ1, REQ3, REQ4, REQ5, REQ6) |
| 거래 번호 단위 테스트 | 두 형식, 빠진 시각과 카드, 가맹점 정리, 해외 금액, 순번(REQ2, REQ7, REQ8) |
| 백엔드 통합 테스트(H2) | 재등록, 삭제 뒤 재등록, 연결한 지출 행이 수정 시각까지 그대로인지, 예산 합계, 다른 가족 거절, 연동 토큰 허용 경로, 도중 실패의 전체 취소 |
| 백엔드 MySQL 테스트 | 같은 묶음을 동시에 두 번 등록하면 한 번만 저장된다. 지출 등록, 카테고리 삭제와 겹쳐도 잠근 뒤의 값을 읽는다. 마이그레이션이 엔티티와 맞는다 |
| 플러그인 테스트 | 입력 검사, 카테고리 이름 변환, 결과 전달, 미리보기 실패와 등록 실패의 오류 구분, 도구 정책과 설명, 배포 번들 |

테스트마다 한국어 시나리오 설명을 붙이고, 예시에는 가상의 가맹점과 금액만 쓴다.

확인할 예외:

- REQ2: 승인번호 없이 가져온 거래를 승인번호가 보이는 화면에서 다시 가져와도 한 건이다. 그 사이 웹에서 메모나 날짜를 고쳤어도 같다.
- REQ2: 시각이 없던 화면의 거래를 시각이 있는 화면에서 다시 가져와도 한 건이다. `**34` 와 `1234` 도 같은 카드로 본다.
- REQ2: 한 요청에 승인번호가 같고 한쪽만 카드가 보이는 두 줄이 있으면 한 건만 저장한다.
- REQ2: 화면을 일부만 읽고 다음에 전체를 읽으면 앞서 저장한 줄은 이미 있음이고 나머지만 새 거래다.
- REQ2: 같은 날 같은 가게에서 같은 금액을 두 번 샀고 승인번호가 다르면, 첫 거래를 두 화면에서 읽어 둔 뒤에도 둘째 거래가 새로 들어간다.
- REQ3: 같은 금액의 거래 둘이 연결되지 않은 지출 하나를 가리키면 둘 다 묻는다. 한 줄만 그 지출에 연결한다고 답하면 다른 줄은 새 거래가 된다.
- REQ4: 답을 보내기 전에 고른 지출이 삭제되면 저장하지 않고 `resolution_failed` 로 준다.
- REQ4: 같은 날 같은 금액이고 가맹점이 다르며 시각을 모르면 조용히 빼지 않고 묻는다.
- REQ4: 두 결제를 합쳐 적은 지출 하나에 두 줄을 연결할 수 있고, 다시 가져오면 둘 다 이미 있음이다. 한 줄만 연결했거나 다른 날 가져오면 나머지 줄은 새로 넣지 않고 묻는다.
- REQ6: 같은 날 승인하고 전액 취소한 거래는 저장되지 않는다. 취소 줄을 `duplicate_row` 로 버리지 않는다.
- REQ6: 같은 구매를 두 번에 나눠 부분 취소하면 두 금액을 합쳐 비교한다.
- REQ6: 원래 구매가 저장돼 있지 않은 취소가 승인번호가 다른 지출의 환급으로 바로 이어지지 않는다.
- REQ6: 취소 때문에 지출을 지운 뒤 승인번호 없는 같은 취소를 다시 읽으면 다른 지출을 가리키지 않는다.
- REQ6: 구매가 답을 기다리는 동안 그 취소를 다른 지출의 환급으로 권하지 않는다.
- REQ7: 같은 거래의 원화 금액이 나중에 달라져도 저장된 금액을 바꾸지 않고 새로 넣지 않는다.

## 결정

| 결정 | 종류 | ADR 또는 필요 없음의 이유 | 현재 규칙의 원본 |
| --- | --- | --- | --- |
| 카드 거래 테이블과 거래 번호의 형식 | architecture | PR 1 에서 `backend/docs/adr/` 에 쓴다. 저장한 뒤에는 바꾸기 어렵다. 번호는 다른 기능의 ADR 과 겹치지 않게 그때 정한다 | 이 문서의 저장과 거래 번호 |

| ID | 결정 | 답 | 누가 | 근거 |
| --- | --- | --- | --- | --- |
| DECISION1 | 대조할 자리 | 플러그인이 아니라 백엔드가 가족을 잠그고 대조한다 | 작성자 | 토스 가져오기는 플러그인이 조회한 뒤 한 건씩 보내므로 동시에 부르면 겹칠 수 있다. 확인 없이 넣는 기능에는 DB 의 보장이 필요하다 |
| DECISION2 | 거래 번호를 둘 자리 | 지출의 칸 대신 새 테이블에 둔다 | 작성자 | 처음 요청은 지출에 출처와 거래 번호 칸을 더하는 것이었다. 칸 하나로는 같은 지출을 다른 화면에서 읽은 번호를 함께 남길 수 없고, 할부에도 칸이 필요하며, 번호를 붙일 때 지출을 고쳐야 한다. 웹에서 지출을 고치면 처음 읽은 시각도 사라져 중복을 막지 못한다. 가족 안에서 번호가 한 번만 저장되는 조건은 같다 |
| DECISION3 | 도구 나눔 | 미리보기와 등록을 두 도구로 둔다 | 작성자 | 정책이 도구 단위다. 조회와 쓰기를 한 도구에 두면 미리보기도 쓰기로 다뤄진다 |
| DECISION4 | 정기 지출과의 충돌 | 정기 지출 생성은 바꾸지 않고 가져오기가 기다리게 한다 | 작성자 | 자동 생성의 규칙과 고정지출 합계를 그대로 유지한다 |
| DECISION5 | 할부의 거래 번호 | 지출과 같은 테이블에 두고 같은 유일 키를 쓴다 | 작성자 | 번호가 없으면 다시 가져올 때마다 할부가 또 생긴다 |
| DECISION6 | 카드사 값 | 정한 목록만 받는다 | 작성자 | 카드사 이름을 다르게 적으면 번호가 달라져 중복을 막지 못한다. 목록에 값을 더하는 것은 호환된다 |

## PR 나눔

| 번호 | 이름 | 맡는 요구사항 | 앞 PR |
| --- | --- | --- | --- |
| 1 | 백엔드 거래 번호와 가져오기 API | REQ1, REQ2, REQ3, REQ4, REQ5, REQ6, REQ7, REQ8 | - |
| 2 | 플러그인 카드 거래 도구 | REQ1, REQ4, REQ5, REQ6, REQ8 | 1 |

웹 PR 은 없다. 지출과 할부의 기존 테이블과 응답을 바꾸지 않는다. PR 1 은 환급액 기능(#571)의 구현과 결제수단의 백엔드 PR 이 머지된 뒤에, PR 2 는 결제수단의 플러그인 PR 뒤에 시작한다.

- PR 1: 새 모듈 `backend/src/main/java/com/bifos/accountbook/cardimport`. `expense` 와 `installment` 의 저장소와 서비스(대조 조회, 가져오기용 저장). `recurring` 의 예정 지출 조회. `ErrorCode`, `ApiTokenAccessPolicy` 와 그 테스트, 새 마이그레이션, `backend/docs` 의 `data-schema.md`, `flow.md`, `code-architecture.md`, 새 ADR, [ADR-B18](../../../backend/docs/adr/ADR-B18-agent-integration-token.md) 의 허용 경로.
- PR 2: `plugin/src` 의 새 도구 파일, `tools.ts`, `client.ts`, `connector.json`, 새 계약 문서 `plugin/docs/contracts/card-transactions.md`, 스킬의 새 참조 문서와 본문 안내, `plugin/CLAUDE.md` 의 등록 안전 규칙, `plugin/docs` 의 `prd.md` 와 `flow.md`, `CHANGELOG.md`, 버전, `dist` 번들. 안전 규칙에는 "사용자가 시작한 카드 거래 가져오기의 새 거래" 만 확인 예외로 적는다.
