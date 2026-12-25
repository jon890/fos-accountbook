# fos-accountbook backend technical-design 오버레이

`technical-design` 스킬에 백엔드 ADR 표기를 준다. ADR 구조와 넣지 않을 것은 스킬의 `adr-rules.md` 가 소유한다.

## ADR 표기 중 이 레포에서만 다른 것

- **번호 접두어**: 백엔드 ADR 은 `ADR-BNN` 을 쓴다. 프론트엔드의 ADR-F 와 번호 공간이 따로다.
- **파일과 목록**: `backend/docs/adr/ADR-BNN-{slug}.md` 를 만들고 `backend/docs/adr/INDEX.md` 표에 한 줄을 더한다. 링크는 앵커 없이 파일로 연결한다.

## 채워진 ADR 예시

새 ADR 을 쓸 때 아래를 먼저 읽고 그 수준을 맞춘다. 예시 본문은 이 문서에 복제하지 않는다.

| 무엇을 보려면 | 어느 ADR |
| --- | --- |
| 대안 기각을 어느 수준으로 쓰나 | [ADR-B12](../docs/adr/ADR-B12-recurring-expense-scheduler.md) — Quartz 를 왜 쓰지 않았는지를 테이블 수와 가용성 정책으로 나눠 각각 한 줄로 남긴다 |
| 점검에서 본 문제를 맥락으로 어떻게 쓰나 | [ADR-B24](../docs/adr/ADR-B24-family-without-transaction-collections.md) — 등록할 때마다 가족의 지출 전체가 조회된 원인과, 그 컬렉션을 읽는 코드가 없다는 확인만 담는다 |
| 트레이드오프를 어떻게 쓰나 | [ADR-B12](../docs/adr/ADR-B12-recurring-expense-scheduler.md) — 달이 바뀌면 복구하지 못하는 제약과 직접 적는 우회 방법을 짝지어 적는다 |
| 적용 범위를 어떻게 한정하나 | [ADR-B21](../docs/adr/ADR-B21-business-date-asia-seoul.md) — 적용하는 곳과 함께 해당하지 않는 엔티티 기본값과 응답 시각도 적는다 |
