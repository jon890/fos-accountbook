# fos-accountbook review-fix 오버레이 (저장소 공통)

## 저장소 배치

| 값 | 값 |
| --- | --- |
| docs 경로 | `docs/` |
| tasks 경로 | `tasks/` |
| plan 접두사 | `mono-` |

## 봇 심각도 표기

코드 리뷰 봇은 `chatgpt-codex-connector[bot]` 이다.
Codex 줄 댓글의 배지(`![P0 Badge]`~`![P3 Badge]`)에서 등급을 읽는다. P0·P1·P2 는 머지를 막고 P3 은 권장으로 분류한다. 리뷰 기준은 [AGENTS.md 의 Code Review Rules](../AGENTS.md#code-review-rules) 를 따른다.

검증 명령과 학습 누적 위치는 바뀐 하위 프로젝트의 오버레이를 따른다.
