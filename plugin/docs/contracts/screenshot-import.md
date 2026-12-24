# 화면 가져오기 계약

소비자: `accountbook-api` 스킬을 따르는 에이전트

토스 소비 화면에서 읽은 거래를 검증하고 등록하는 두 도구 `preview_screenshot_import` 와 `submit_screenshot_import` 의 입력과 결과다.
입력 형식의 정본은 [screenshot-contracts.ts](../../src/screenshot-contracts.ts) 다. 화면을 읽는 규칙은 [스킬](../../skills/accountbook-api/SKILL.md#토스-화면-가져오기)이 갖는다.

이미지, 거래 후보와 등록 결과는 파일로 저장하지 않는다.

## 입력

두 도구는 같은 입력을 받는다. 등록 도구만 확인 칸 둘을 더 받는다.

| 필드 | 형식 | 제약 |
| --- | --- | --- |
| `familyUuid` | UUID | 선택. 없으면 기본 가족 |
| `days` | 배열 | 1~31개의 날짜별 추출 결과 |
| `defaultCategoryName` | 문자열 | 선택. `categoryName` 이 없는 거래에 쓰며 거래 종류와 같은 카테고리만 허용 |
| `confirmBatchId` | `toss-` 뒤 16자리 hex | 등록 도구만. 사용자가 확인한 미리보기의 묶음 ID |
| `confirmed` | `true` | 등록 도구만. 사용자 확인을 받은 때에만 전달 |

날짜 객체는 다음 필드를 가진다.

| 필드 | 형식 | 제약 |
| --- | --- | --- |
| `date` | `YYYY-MM-DD` | 유효한 날짜. 선택한 날짜는 오늘의 한국 날짜보다 미래일 수 없다 |
| `dateSource` | `screen`, `received-date`, `user-confirmed` | 연도의 근거 |
| `dateEvidence` | 객체 | 화면에서 읽은 `screenMonth`, `screenDay` 와 `yearSource`. 월과 일이 `date` 와 같아야 한다 |
| `completeness` | `complete`, `partial` | 잘린 날짜 구분 |
| `selectedForImport` | boolean | 선택. `partial` 은 값과 관계없이 제외 |
| `expectedTotals` | 객체 또는 `null` | 화면 일별 수입과 지출 합계 |
| `transactions` | 배열 | 화면 위에서 아래 순서. 날짜당 최대 200건 |

`received-date` 는 화면에 연도가 없어 요청을 받은 날의 한국 날짜로 연도를 추정했다는 뜻이다.

거래 객체는 다음 필드를 가진다.

| 필드 | 형식 | 제약 |
| --- | --- | --- |
| `rowIndex` | 양의 정수 | 같은 날짜에서 유일 |
| `type` | `expense`, `income` | 필수 |
| `amount` | 양의 정수 | 원 단위. 9,999,999,999 이하 |
| `description` | 문자열 | 화면의 거래 설명. 1~1000자 |
| `paymentMethod` | 문자열 또는 `null` | 화면에 있을 때만. 50자 이하. 지출은 결제수단으로 따로 저장하고, 수입은 결제수단 칸이 없어 `설명 \| 결제수단` 으로 합친다 |
| `categoryName` | 문자열 또는 `null` | 50자 이하. 없으면 `defaultCategoryName` 사용 |
| `confidence` | 객체 | `amount`, `description`, `date` 별 `high`, `medium`, `low` |
| `evidence` | 객체 | 화면에서 읽은 금액과 설명 원문. 묶음 ID 에 들어가지 않는다 |

- 화면에 거래 시각이 없으므로 가계부 API 의 `date` 에는 해당 날짜 `12:00:00` 을 사용한다. 실제 거래 시각이 아니라 시간대 변환으로 날짜가 바뀌지 않게 하는 값이다.
- 화면 가져오기는 지출의 `excludeFromBudget` 을 보내지 않으므로 API 기본값을 따른다.
- 설명과 카테고리 이름은 앞뒤 공백을 떼고 연속 공백을 하나로 줄여 비교하고 등록한다.
- 거래의 `expense` 와 `income` 에 따라 같은 종류의 카테고리에서 이름을 찾는다. 수입과 지출이 섞인 화면에서는 거래별 `categoryName` 을 지정한다.

## 미리보기 결과

미리보기 도구는 조회만 하며 등록 요청을 보내지 않는다.

| 필드 | 내용 |
| --- | --- |
| `batchId` | 가족, 기본 카테고리, 날짜별 거래 내용과 새로 등록할 후보 목록의 SHA-256 앞 16자리에 `toss-` 를 붙인 값 |
| `familyUuid` | 등록할 가족 |
| `submissionReady` | `blockers` 가 없고 새로 등록할 거래가 하나 이상일 때만 `true` |
| `pendingCount` | 새로 등록할 거래 수 |
| `alreadyRegisteredCount` | 기존 기록과 짝이 지어져 건너뛸 거래 수 |
| `blockers` | 등록을 막는 사유 |
| `warnings` | 확인이 필요한 사유 |
| `days` | 날짜별 `status`, 화면 합계, 계산 합계와 수입·지출 건수 |
| `candidates` | 선택된 거래의 `candidateId`, 날짜, 종류, 금액, 설명, 결제수단(`paymentMethodName`), 카테고리, `reviewReasons`, `existingMatch`, `existingUuid`, `existingMatchKind` |
| `newPaymentMethods` | 새로 등록할 지출의 결제수단 가운데 지금 목록에 없는 이름. 등록할 때 추가하며, 삭제한 이름이면 되살린다. 미리보기는 만들지 않는다 |

`blockers` 가 없고 `pendingCount` 가 0이면 화면의 거래가 모두 이미 등록된 상태다.

날짜의 `status` 는 다음과 같다. 합계는 원 단위 정수로 계산해 비교한다.

| 상태 | 의미 |
| --- | --- |
| `exact` | 상세 합계와 화면 요약이 일치 |
| `mismatch` | 수입 또는 지출 합계 불일치 |
| `incomplete` | 날짜가 화면에서 잘림 |
| `unavailable` | 화면 요약을 추출하지 못함 |

### 차단과 확인 사유

날짜 단위 사유는 `<날짜>:`, 거래 단위 사유는 `<candidateId>:` 가 앞에 붙는다.
`no_complete_day_selected` 와 `too_many_transactions` 는 묶음 전체의 사유라 접두어가 없다.

| `blockers` 의 사유 | 조건 |
| --- | --- |
| `no_complete_day_selected` | 선택된 완전한 날짜가 없음 |
| `daily_totals_mismatch`, `expected_totals_unavailable` | 일별 합계가 다르거나 화면 요약이 없음 |
| `low_confidence_required_field` | 선택된 거래에 `low` 신뢰도 필드가 있음 |
| `duplicate_row_index`, `no_transactions`, `duplicate_date` | 행 번호 중복, 거래 없는 날짜, 같은 날짜가 두 번 |
| `date_in_future`, `date_evidence_mismatch` | 미래 날짜 또는 화면 월·일과 다른 날짜 |
| `date_source_mismatch` | `dateSource` 와 `dateEvidence.yearSource` 가 다름 |
| `inferred_year_too_old` | 연도를 추정했는데 날짜가 오늘보다 1년 이상 앞섬 |
| `category_required`, `category_not_found` | 카테고리가 없거나 해당 거래 종류의 목록에서 하나로 정해지지 않음 |
| `description_too_long` | 수입에서 결제수단을 합친 설명이 1000자를 넘음 |
| `too_many_transactions` | 선택된 거래가 100건을 넘음 |

`warnings` 는 `partial_day_excluded`, `year_inferred_from_received_date`, `field_confidence_requires_review` 다.

### 이미 등록된 거래의 대조

화면의 일별 합계가 맞으면 그 날짜에 같은 금액과 설명의 거래가 몇 건인지 정해진다.
그래서 도구는 같은 날짜와 금액의 기존 기록 가운데 설명이 같은 것을 거래와 한 건씩 짝짓고, 짝이 지어진 거래의 `existingMatch` 를 `true` 로 둔다.

지출은 아래 순서로 짝짓는다.

| 순서 | `existingMatchKind` | 짝이 되는 기록 |
| --- | --- | --- |
| 1 | `exact` | 설명과 결제수단 이름이 모두 같다. 둘 다 결제수단이 없는 것도 같다 |
| 2 | `exact` | 설명이 옛 형식 `설명 \| 결제수단` 과 같다. 웹에서 나중에 골랐을 수 있으므로 기록에 달린 결제수단은 보지 않는다 |
| 3 | `description-only` | 설명만 같다. 기록의 결제수단이 없거나 이름이 다르다 |
| 4 | `description-only` | 옛 형식 `설명 \| 결제수단` 에서 결제수단만 다르다. 화면의 이름을 목록의 비슷한 이름으로 고쳐 보냈을 수 있다. 결제수단이 없는 거래에는 쓰지 않는다 |

- 결제수단 이름은 가계부 서버처럼 공백을 정리하고 대소문자를 구별하지 않고 비교한다.
- 수입은 결제수단까지 합친 설명이 같은 기록이 `exact`, 결제수단을 뺀 설명이 같은 기록이 `description-only` 다.
- 설명과 금액이 같고 카드만 다른 두 거래도 한 건씩 짝지어 구별한다. 등록한 뒤 결제수단의 이름을 바꿔도 `description-only` 로 알아본다.
- 기록 하나는 거래 한 건과만 짝이 된다. 같은 거래가 두 건이고 기록이 하나면 한 건만 등록한다.
- 짝이 지어진 거래는 등록하지 않으며 카테고리 사유로 막지 않는다.
- 설명을 다르게 적은 기존 기록은 같은 거래로 보지 못한다. 미리보기에서 사용자가 확인한다.
- 가계부는 가족 단위라 다른 구성원이 넣은 같은 날짜, 금액, 설명의 기록도 짝이 된다. `description-only` 거래는 미리보기에서 따로 보여 주고 사용자가 확인한다.

## 등록 결과

등록 도구는 미리보기와 같은 검증을 처음부터 다시 하고, 화면 순서대로 한 건씩 등록한다.
첫 거래를 보내기 전에 새로 등록할 지출의 결제수단을 모두 추가해 UUID 를 받는다. 추가가 실패하면 거래를 보내지 않고 그 오류 코드로 끝난다. 이미 추가한 결제수단은 남고, 다시 가져오면 같은 것을 쓴다.

성공하면 `{ batchId, status: "completed", submitted, created }` 를 반환한다.
새로 등록할 거래가 없으면 등록 요청 없이 `submitted: 0` 으로 성공한다.
`created` 의 각 항목은 `candidateId`, `date`, `type`, `amount` 와 원격 `uuid` 다.

| 오류 코드 | 조건 | 추가 필드 |
| --- | --- | --- |
| `ACCOUNTBOOK_IMPORT_CONFIRMATION_MISMATCH` | 다시 계산한 묶음 ID 가 `confirmBatchId` 와 다름 | 없음 |
| `ACCOUNTBOOK_IMPORT_IN_PROGRESS` | 같은 가족과 같은 내용의 등록 요청이 같은 프로세스에서 진행 중임 | 없음 |
| `ACCOUNTBOOK_IMPORT_NOT_SUBMITTABLE` | `blockers` 가 있음 | `batchId`, `blockers` |
| `ACCOUNTBOOK_IMPORT_PARTIAL` | 등록 도중 요청이 실패함 | `batchId`, `cause`, `created`, `uncertain`, `notSubmitted` |

- `ACCOUNTBOOK_IMPORT_PARTIAL` 을 뺀 오류는 이 호출에서 거래를 하나도 등록하지 않는다.
- 불일치 오류는 새 묶음 ID 를 알려 주지 않는다. 묶음 ID 는 미리보기에서만 얻는다. 기존 기록이 달라지면 묶음 ID 도 달라지므로, 앞서 확인한 ID 로 다시 보내면 불일치 오류다.
- 기존 기록 조회가 날짜당 100페이지를 넘으면 `ACCOUNTBOOK_SUMMARY_LIMIT` 로 중단한다.

### 부분 실패

서버는 실패 뒤 남은 거래를 보내지 않고 자동으로 다시 시도하지 않는다.

- `uncertain` 은 네트워크 오류나 5xx 로 실패해 저장됐는지 알 수 없는 한 건이다.
- 4xx 로 거절된 건은 저장되지 않았으므로 `uncertain` 은 `null` 이고 그 건이 `notSubmitted` 의 첫 항목이다.
- 첫 요청이 4xx 로 거절되면 등록된 것이 없으므로 `ACCOUNTBOOK_UNAUTHORIZED` 같은 원래 오류 코드를 반환한다.
- 미리보기를 다시 만들면 등록된 거래가 `existingMatch` 로 나오므로 남은 거래만 새 묶음 ID 로 등록한다. `uncertain` 이던 한 건도 저장됐다면 이때 이미 등록된 것으로 나온다.

## 호환

입력 칸이나 사유를 바꾸면 같은 변경에서 [connector.json](../../connector.json) 의 도구 설명과 스킬의 사유별 대응 표를 고친다.
도구와 스킬은 한 plugin 으로 함께 배포된다. 도구가 바뀐 판의 반영 방법은 [plugin 설치 계약](plugin-install.md#호환)을 따른다.
