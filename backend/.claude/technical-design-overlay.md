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
| 라이브러리 고유 함정을 어떻게 남기나 | [ADR-B15](../docs/adr/ADR-B15-flyway-backtick-convention.md) — H2 가 MySQL 예약어를 검증하지 못한 관찰과 재발 지점만 담고 구현은 코드에 맡긴다 |
| 트레이드오프를 어떻게 쓰나 | [ADR-B13](../docs/adr/ADR-B13-recurring-expense-update.md) — 감수한 제약과 사용자에게 안내할 우회 방법을 짝지어 적는다 |
| 적용 범위를 어떻게 한정하나 | [ADR-B15](../docs/adr/ADR-B15-flyway-backtick-convention.md) — 어느 버전부터 적용하고 이미 적용된 분은 왜 건드리지 않는지 적는다 |
