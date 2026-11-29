# fos-accountbook frontend technical-design 오버레이

`technical-design` 스킬에 프론트엔드 ADR 표기를 준다. ADR 구조와 넣지 않을 것은 스킬의 `adr-rules.md` 가 소유한다.

## ADR 표기 중 이 레포에서만 다른 것

- **번호 접두어**: 프론트 ADR 은 `ADR-FNN` 을 쓴다.
    - 백엔드 결정은 `backend/docs/adr/INDEX.md` 의 ADR-B, 저장소 전체 결정은 루트 `docs/adr/INDEX.md` 의 ADR-M 이 소유한다. 여기에는 쓰지 않는다.
- **파일과 목록**: `frontend/docs/adr/ADR-FNN-{slug}.md` 를 만들고 `frontend/docs/adr/INDEX.md` 표에 한 줄을 더한다. 링크는 앵커 없이 파일로 연결한다.
- **제목 날짜**: 제목 끝에 `(YYYY-MM-DD)` 를 붙인다.

## 채워진 ADR 예시

새 ADR 을 쓸 때 아래를 먼저 읽고 그 수준을 맞춘다. 예시 본문은 이 문서에 복제하지 않는다.

| 무엇을 보려면 | 어느 ADR |
| --- | --- |
| 대안 기각을 어느 수준으로 쓰나 | [ADR-F13](../docs/adr/ADR-F13-oklch-color-system.md) — 기각 2건을 각각 한두 줄로, 왜 아닌지까지 남긴다 |
| 트레이드오프를 어떻게 쓰나 | [ADR-F28](../docs/adr/ADR-F28-toss-blue-brand-color.md) — 감수한 비용과 그것이 생긴 원인을 짝지어 적는다 |
| 실측으로 기각한 근거를 어떻게 남기나 | [ADR-F29](../docs/adr/ADR-F29-tailwind-markdown-scan.md) — 미채택 이유를 별 항목으로 빼고 재현 날짜와 함정 코드를 붙인다 |
| 적용 범위를 어디까지 적나 | [ADR-F14](../docs/adr/ADR-F14-pretendard-variable-font.md) — 파일 경로와 토큰 이름까지만, 코드 블록 없이 |
