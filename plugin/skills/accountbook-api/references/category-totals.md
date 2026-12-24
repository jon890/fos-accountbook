# 카테고리별 합계 계산 예시

`output: "file"`로 받은 `file`과 `count`를 해당 변수에 넣고 코드 실행 도구로 스크립트를 실행한다.
가계부 도구를 코드 안에서 다시 호출하지 않고, 이미 받은 JSONL 파일만 읽는다.
계산 결과는 총 건수, 전체 합계와 카테고리별 합계다.
지출은 결제 금액(`amount`)이 아니라 환급액을 뺀 실부담액(`netAmount`)을 더한다. 수입에는 `netAmount` 칸이 없어 `amount`를 더한다.
전액 환급받은 지출은 실부담액이 0원이다. 건수에는 들어간다.
전체 합계(총지출)는 예산 제외 지출도 포함한다. 예산 대상 합계는 아래 「예산 대상 합계」 를 쓴다.

```python
import json
from collections import defaultdict

result_file = "/connector-output/list_expenses-example.jsonl"  # 목록 응답의 file
expected_count = 0  # 목록 응답의 count
totals = defaultdict(int)
count = 0
with open(result_file, encoding="utf-8") as records:
    for line in records:
        record = json.loads(line)
        amount = record.get("netAmount", record["amount"])
        if type(amount) is not int or amount < 0:
            raise ValueError("정수 금액이 아닙니다")
        key = (record["categoryUuid"], record["categoryName"])
        totals[key] += amount
        count += 1
if count != expected_count:
    raise ValueError("파일의 행 수가 목록 응답과 다릅니다")
print(json.dumps({
    "count": count,
    "totalAmount": sum(totals.values()),
    "categories": [
        {"categoryUuid": key[0], "categoryName": key[1], "totalAmount": total}
        for key, total in sorted(totals.items(), key=lambda entry: entry[1], reverse=True)
    ],
}, ensure_ascii=False))
```

정수 덧셈이므로 소수 오차가 없다. 파일이 없거나 행 수가 다르면 합계를 답하지 않는다.

## 예산 대상 합계

예산 대상 합계는 지출 파일에서 `countsTowardBudget`이 `True`인 행만 더한다.
위 반복문의 본문을 아래처럼 바꾸면 예산 대상 카테고리별 합계가 된다.
행 수는 `count`와 대조해야 하므로 조건보다 먼저 센다.

```python
        record = json.loads(line)
        amount = record.get("netAmount", record["amount"])
        if type(amount) is not int or amount < 0:
            raise ValueError("정수 금액이 아닙니다")
        count += 1
        if record["countsTowardBudget"] is not True:
            continue
        key = (record["categoryUuid"], record["categoryName"])
        totals[key] += amount
```

카테고리 예산 제외와 반복지출 생성분도 예산에서 빠진다. 예산 대상 판정 원칙은 [SKILL.md](../SKILL.md) 의 합계와 통계 규칙이 소유한다.
월 소비 리포트와 예산 대비 평가는 [월 리포트 절차](monthly-report.md)의 스크립트를 쓴다.
