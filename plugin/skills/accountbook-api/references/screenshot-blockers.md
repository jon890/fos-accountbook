# 토스 화면 미리보기의 차단 사유

`preview_screenshot_import`의 `submissionReady`가 `false`일 때 `blockers`의 사유별로 할 일이다.
값을 고치면 미리보기를 다시 보여 준다.

| 사유 | 할 일 |
|---|---|
| `daily_totals_mismatch`, `low_confidence_required_field` | 해당 날짜를 다시 읽는다. 그래도 같으면 값을 확인받는다 |
| `expected_totals_unavailable` | 일별 요약이 보이는 화면을 다시 요청한다 |
| `category_required` | 거래 종류에 맞는 목록을 보여 주고 거래별 `categoryName`을 고르게 한다. 종류가 같으면 `defaultCategoryName`을 쓸 수 있다. 판단을 맡기면 거래 설명으로 정해 보여 준 뒤 등록 확인을 받는다 |
| `category_not_found` | 거래 종류에 맞는 목록에서 다시 고르게 한다 |
| `date_in_future`, `date_evidence_mismatch`, `date_source_mismatch`, `inferred_year_too_old` | 날짜를 다시 읽고 연도를 확인받는다 |
| `duplicate_row_index`, `duplicate_date`, `no_transactions`, `no_complete_day_selected` | 날짜 경계와 행 순서를 다시 읽는다. 완전한 날짜가 없으면 화면을 다시 요청한다 |
| `too_many_transactions`, `description_too_long` | 날짜를 나눠 다시 요청하거나 설명을 화면 그대로 다시 읽는다 |
