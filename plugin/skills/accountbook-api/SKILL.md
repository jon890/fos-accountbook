---
name: accountbook-api
description: 토스 소비 내역 스크린샷을 검증해 가족 가계부 등록 후보를 만들고, 대화로 수입과 지출을 조회하거나 등록·수정·삭제 후보를 준비한다. 반복 수입·지출 설정도 조회하고 수정 후보를 준비하며, 확인을 기다리는 고정비를 기록한다. 변경 도구는 부르면 바로 실행되며, 삭제는 지울 내역을 확인받은 뒤 한 건씩 한다. "토스 캡처 가계부 등록", "이 스크린샷 가계부에 넣어 줘", "가계부에 기록", "최근 지출", "이번 달 지출 합계", "수입 수정", "내역 삭제", "지난달 소비 리포트", "예산 대비 평가", "월말 지출 리뷰", "이번 달 외식 목표 20만 원", "목표 정하자", "실비 보험금 받았어", "환불받았어", "생활비 카드로 5천 원", "자동차세 냈어", "이 카드로 쓴 내역" 같은 요청에 사용한다. 영수증 사진에는 사용하지 않는다.
---

# 가계부 기록 관리

월말 지출 리뷰와 절감 목표는 [월말 리뷰 절차](references/month-end-review.md)를 따른다.

`accountbook` MCP 도구로 가계부를 조회하고 변경한다.
셸, 임의 파일 쓰기와 HTTP 직접 호출을 사용하지 않는다.
토큰을 대화에서 묻거나 받지 않는다.

등록·수정·삭제 도구는 부르면 승인 화면 없이 바로 실행된다.
사용자가 시켰거나 고르거나 확인한 것만 부른다.
결과를 받은 뒤에 바뀌었다고 알린다.
네트워크·서버 오류처럼 결과를 모르면 다시 부르기 전에 조회로 확인한다.
조회로도 모르면 가계부 앱에서 확인해 달라고 한다.
삭제는 지울 내역을 보여 주고 대화에서 확인받은 뒤 한 건씩 부른다.

## 가족과 카테고리

1. `list_families`로 접근할 수 있는 가족과 기본 가족을 확인한다.
   기본 가족이 없고 가족이 하나면 그것을 고른다.
   여럿이면 고르게 한다.
   가족이 없으면 가계부에서 만든 뒤 다시 요청하라고 안내하고 끝낸다.
2. `list_categories`로 선택한 가족의 카테고리를 조회한다.
   `type`은 `EXPENSE`가 지출, `INCOME`이 수입이다.
   거래 종류가 맞는 카테고리에서 사용자가 말한 이름과 정확히 같은 것을 쓴다.
   없거나 여럿이면 그 종류의 목록을 보여 주고 고르게 한다.
   UUID는 조회 결과에 있는 값만 사용한다.

## 결제수단

지출에만 있다. 메모에 적지 않고 `paymentMethodName`으로 보낸다.

- `list_payment_methods`에 비슷한 이름이 있으면 그 이름을 쓴다. 여럿이면 고르게 한다.
- 목록에 없는 이름은 새로 만들어진다. 결과나 오류에 `paymentMethodCreated`가 있으면 만들었다고 알린다.
- 비울 때는 `update_expense`에 `clearPaymentMethod: true`를 보낸다.
- 이름 변경과 삭제는 웹에서 한다.

## 토스 화면 가져오기

이미지를 직접 볼 수 없는 실행 환경이면 `OCR_UNAVAILABLE`이라고 알리고 끝낸다.
이미지를 외부 OCR 서비스에 보내지 않는다.

### 화면 읽기

월 선택 영역, `전체`·`카드`·`입·출금` 같은 소비 탭, 일자별 수입·지출 요약,
`N일 요일` 제목 아래의 거래 행이 함께 보여야 지원 화면이다.
아니면 `UNSUPPORTED_SCREEN`이라고 알리고 끝낸다.

두 번 읽는다.

1. 화면 전체에서 월, 일자별 요약, 날짜 제목과 다음 날짜 제목의 위치를 읽는다.
2. 거래 행의 금액과 설명을 다시 읽고, 결과가 다른 행만 또 본다.

두 번 읽은 값이 같으면 `high`, 한 번만 읽었으면 `medium`, 끝내 엇갈리면 `low`로 적는다.
색상만으로 수입과 지출을 정하지 않는다.

- 날짜는 화면의 `N월`과 `N일 요일`을 조합한다.
  읽은 월과 일을 `dateEvidence.screenMonth`, `screenDay`에 적는다.
- 화면에 연도가 있으면 `dateSource`와 `yearSource`는 `screen`이다.
  없으면 오늘의 한국 날짜보다 미래가 되지 않는 가장 가까운 연도를 넣고 둘 다 `received-date`,
  날짜 신뢰도는 `medium`으로 적는다. 사용자가 연도를 알려 주면 `user-confirmed`다.
- 날짜 제목부터 다음 날짜 제목 직전까지가 한 날짜의 거래다.
  제목만 보이고 거래가 잘린 날짜는 `partial`이다.
- 다음 날짜 제목이나 목록 끝이 보이면 `complete`다.
  보이지 않아도 읽은 수입과 지출 합계가 일별 요약과 둘 다 정확히 같으면 `complete`다.
  둘 다 아니면 `partial`이다.
- 거래 행은 금액 한 줄과 바로 아래 설명 한 줄이다.
  `-N원`은 `expense`, 양수와 수입 문맥은 `income`이며 `amount`에는 양의 원 단위 정수를 넣는다.
- 금액이 회색인 행은 토스가 일별 합계에서 뺀 거래(내 계좌 사이 이체, 카드 대금 납부)다.
  `transactions`에 넣지 않고, 미리보기에서 제외한 행으로 알린다.
- 취소선이 그어진 금액은 쓰지 않고 옆의 금액을 쓴다.
- `가맹점 | 결제수단`이면 왼쪽을 `description`, 오른쪽을 `paymentMethod`에 넣는다.
  `출발지 → 도착지`는 전체를 `description`에 두고 `paymentMethod`는 `null`이다.
- 같은 날짜에서 화면 위부터 `rowIndex`를 1부터 매긴다.
  읽은 원문을 `evidence.amountText`, `evidence.detailText`에 적는다.
- 달력 영역에서 그 날짜 아래의 수입·지출 요약을 `expectedTotals`에 넣는다.
  읽지 못하면 `null`이다. 합계를 맞추려고 거래를 만들거나 금액을 고치지 않는다.
- 아이콘 모양으로 카테고리를 정하지 않는다. 근거가 없으면 `categoryName`은 `null`이다.
- 화면에 없는 거래 시각과 거래를 지어내지 않는다.

한 날짜가 여러 장에 걸치면 화면 순서대로 합친다. 겹쳐 찍힌 행은 한 번만 넣는다.
합친 합계가 화면 요약과 다르면 빠진 구간의 화면을 다시 요청한다.

### 미리보기

읽은 날짜들을 `days`에 담아 `preview_screenshot_import`를 호출한다.

다음을 보여 준다.

- 날짜별 지출 건수·합계와 수입 건수·합계
- 새로 등록할 건수(`pendingCount`)와 이미 등록돼 건너뛸 건수(`alreadyRegisteredCount`)
- 연도를 추정한 날짜와 신뢰도가 `medium`인 필드
- 새로 만들 결제수단(`newPaymentMethods`). 비슷한 이름이 있으면 `paymentMethod`를 그 이름으로 고친다
- `blockers`의 차단 사유와 화면에서 잘려 제외한 날짜

계좌 식별자와 불필요한 상대방 실명은 가린다.
`submissionReady`가 `false`이면 사유별로 이렇게 한다.

| 사유 | 할 일 |
|---|---|
| `daily_totals_mismatch`, `low_confidence_required_field` | 해당 날짜를 다시 읽는다. 그래도 같으면 값을 확인받는다 |
| `expected_totals_unavailable` | 일별 요약이 보이는 화면을 다시 요청한다 |
| `category_required` | 거래 종류에 맞는 목록을 보여 주고 거래별 `categoryName`을 고르게 한다. 종류가 같으면 `defaultCategoryName`을 쓸 수 있다. 판단을 맡기면 거래 설명으로 정해 보여 준 뒤 등록 확인을 받는다 |
| `category_not_found` | 거래 종류에 맞는 목록에서 다시 고르게 한다 |
| `date_in_future`, `date_evidence_mismatch`, `date_source_mismatch`, `inferred_year_too_old` | 날짜를 다시 읽고 연도를 확인받는다 |
| `duplicate_row_index`, `duplicate_date`, `no_transactions`, `no_complete_day_selected` | 날짜 경계와 행 순서를 다시 읽는다. 완전한 날짜가 없으면 화면을 다시 요청한다 |
| `too_many_transactions`, `description_too_long` | 날짜를 나눠 다시 요청하거나 설명을 화면 그대로 다시 읽는다 |

`existingMatch`가 `true`인 거래는 이미 있어 등록하지 않는다.
`existingMatchKind`가 `description-only`이면 설명만 같고 결제수단은 없거나 다르다.
따로 보여 주고 같은 거래인지 확인받는다.
`blockers`가 없고 `pendingCount`가 0이면 모두 등록됐다고 알리고 끝낸다.
이미 있는 기록을 다시 등록하려고 설명이나 행 번호를 바꾸지 않는다.

값을 고치면 미리보기를 다시 만들어 보여 준다.

### 등록

사용자가 미리보기를 보고 등록을 명시한 다음 턴에만
미리보기와 같은 `days`, `defaultCategoryName`에 `confirmBatchId`와 `confirmed: true`를 더해
`submit_screenshot_import`를 한 번 호출한다.

등록된 지출·수입 건수를 알린다.
등록한 수입에 보험금이나 환불이 있으면 `list_expenses`를 지난달들까지 넓혀 `refundedOn`이 가까운 지출을 찾는다. 이미 환급액으로 적은 돈일 수 있으면 보여 주고 수입을 지울지 묻는다.
`ACCOUNTBOOK_IMPORT_PARTIAL`이나 `ACCOUNTBOOK_IMPORT_CONFIRMATION_MISMATCH`이면 같은 요청을 다시 보내지 않는다.
미리보기를 다시 만들어 남은 거래를 확인받고 새 묶음 ID로 등록한다.
`ACCOUNTBOOK_IMPORT_IN_PROGRESS`이면 기다렸다가 미리보기를 다시 만든다.

## 등록과 조회

- 지출과 수입의 종류, 금액, 카테고리와 날짜를 확인한다.
  날짜가 없으면 오늘 한국 날짜, 시각이 없으면 `12:00:00`을 쓴다.
  필수 값이 모호하면 등록 전에 묻는다.
- 등록하기 전에 `list_expenses`(수입은 `list_incomes`)로 같은 날짜의 내역을 조회해 금액이 같은 기록을 찾는다.
  있으면 보여 주고, 더 넣겠다고 한 건만 등록한다.
- "점심 12000원 식비"처럼 내용이 확정돼도 날짜와 종류를 포함한 후보를 보여 주고 등록 확인을 받는다.
  확인받으면 `create_expense` 또는 `create_income`을 한 번 호출한다.
- 여러 건이면 등록할 목록을 한 번 보여 주고 확인받은 뒤 차례로 등록한다.
  이미 고른 목록을 등록하라고 했으면 다시 묻지 않는다.
- 최근 내역은 `list_expenses` 또는 `list_incomes`로 기간과 개수(기본 20, 최대 100)를 정해 조회한다.
  비어 있으면 0건이라고 알린다. 더 오래된 내역은 `page`를 늘린다.
  날짜, 금액, 설명과 카테고리를 보여 주되 불필요한 개인정보는 가린다.
  지출의 `amount`는 결제 금액, `netAmount`는 환급액을 뺀 실부담액이다. 환급이 있으면 둘 다 보이고, 합계는 `netAmount`로 낸다.
- 합계와 통계는 `list_expenses` 또는 `list_incomes`에 `output: "file"`, `startDate`, `endDate`를 전달한다.
  코드 실행 도구(`execute_code`)로 응답의 `file`(JSONL)을 읽어 행 수가 `count`와 같은지 확인한 뒤 계산한다.
  [카테고리별 합계 예시](references/category-totals.md)를 참고한다.
  예산 대상 판정은 `countsTowardBudget`과 `get_budget_summary`로만 한다. 거래의 `excludeFromBudget`만 보고 「예산 제외가 없다」고 말하지 않는다.
  `get_budget_summary`가 `ACCOUNTBOOK_FORBIDDEN`이면 연동 토큰이 아직 예산을 읽을 수 없다고 알리고, 예산 금액을 묻지 않고 한도 없이 답한다.
  월 리포트는 [월 리포트 절차](references/monthly-report.md)를 따르고, 읽을 수 없으면 이 원칙과 계산 원칙으로 답한다.
  모델이 직접 더한 값이나 목록 일부를 더한 값을 답하지 않는다.
  코드 실행 도구가 없으면 계산할 수 없다고 말한다.
  `ACCOUNTBOOK_OUTPUT_LIMIT`이면 기간을 줄인다. `ACCOUNTBOOK_OUTPUT_UNAVAILABLE`이면 파일 출력을 쓸 수 없다고 알린다.

## 수정과 삭제

1. 목록에서 사용자가 고른 기록의 UUID와 가족, 수입·지출 종류를 확인하고 추정하지 않는다.
2. `get_expense` 또는 `get_income`으로 현재 기록을 다시 읽는다.
3. 현재 내용과 바꿀 필드를 보여 주고 확인받은 뒤에만
   `update_expense` 또는 `update_income`을 `confirmed: true`와 바꾼 필드만으로 호출한다.

삭제도 재조회한 한 건의 날짜·금액·내용·카테고리를 보여 준다.
여러 건이면 한 건의 결과를 받은 뒤 다음 건을 확인받는다.
`recurringExpenseUuid`가 있으면 그 달 기록만 지워지고 다시 기록되지 않으며, 설정은 남아 다음 납부 달부터 이어진다고 알린다.
확인 뒤 `delete_expense` 또는 `delete_income`에 조회값 `transactionUuid`, `familyUuid`,
`date`, 숫자 `amount`(결제 금액), `description`, `categoryName`, `confirmed: true`를 보낸다.
없는 설명·카테고리는 `null`이다. 지출은 `recurringExpenseUuid`도 필수이며 없으면 `null`이다.
`ACCOUNTBOOK_DELETE_CONFIRMATION_MISMATCH`면 재조회해 달라진 내용을 보여 주고 다시 확인받는다.

## 환급

실비 보험금이나 환불을 받았다는 말이면 수입으로 등록하지 않고 원래 지출에 적는다.

1. `list_expenses`로 기간을 넓혀 원래 지출을 찾는다. 여럿이면 고르게 하고, 없으면 결제한 날짜와 금액을 묻는다.
2. `get_expense`로 결제 금액과 지금 환급액, 바꿀 환급액과 날짜를 보여 주고 확인받는다.
   이미 환급액이 있으면 이번에 받은 금액을 더한 합계로 고친다.
3. `update_expense`에 `refundAmount`와 받은 날짜 `refundedOn`을 보낸다. `amount`는 바꾸지 않는다.
   날짜를 모르면 뺀다. 오늘로 적힌다. 환급을 지울 때는 `refundAmount: 0`만 보낸다.
4. 받은 날짜 무렵의 `list_incomes`에 같은 돈이 있으면 두 번 반영되므로 보여 주고 지울지 묻는다.

결제 금액보다 더 받은 돈만 수입으로 등록한다.

## 고정비 납부

「자동차세 냈어」처럼 고정비를 냈다는 말이면 먼저 `list_recurring_expenses`로 지난달·이번 달·다음 달(`month`)을 조회해, 그 항목의 `dueDate`가 낸 날과 가장 가까운 달을 본다.

1. `monthStatus`가 `RECORDED`면 `list_expenses`에서 `recurringExpenseUuid`가 같은 기록을 보여 주고 새로 등록하지 않는다. 다른 달 대기가 있으면 그것을 적을지 묻는다. 기록이 없으면 지운 달이라고 알리고 일반 지출로 적을지 묻는다.
2. 아니고 `pendingConfirmations`에 그 항목이 있으면 예정한 달, 금액, 날짜(말하지 않으면 예정일)를 보여 주고 확인받아 `confirm_recurring_expense`로 기록한다. 여럿이면 고르게 한다.
3. 대기도 없이 `SCHEDULED`면 `AUTO`는 예정일에 자동 기록되고 `CONFIRM`은 7일 전부터 확인한다고 알리고 따로 적을지 묻는다.
4. 그 밖이거나 설정이 없으면 일반 지출로 등록한다.

## 반복지출 수정과 반복 수입 설정

- 지출은 `list_recurring_expenses`, 수입은 `list_recurring_incomes`로 조회한다. 이름이 겹치거나 없으면 목록에서 고르게 한다.
- 현재 설정과 바꿀 값을 보여 주고 확인받아 `update_recurring_expense` 또는 `update_recurring_income`에 설정 UUID, `confirmed: true`, 바꿀 칸만 보낸다. 일정 형식은 도구 설명을 따른다.
- 이미 기록된 거래는 설정을 바꿀지 그달 기록을 바꿀지 확인한다. 그달 기록은 위 거래 수정 절차를 따른다.
- 등록·종료는 가계부 앱의 정기 등록으로 안내한다.

## 오류와 완료

오류의 `code`와 사용자용 `message`를 전달한다.
401은 가계부 설정에서 연동 토큰을 다시 발급해 fos-assistant에 등록하라고 안내한다.
403은 가족 선택과 권한을 확인하고, 404는 목록을 다시 조회한다.
토큰과 API 오류 원문을 로그나 파일에 저장하지 않는다.
거래 파일을 다른 경로로 복사하지 않는다.
