# fos-accountbook review-fix 오버레이

## 저장소 배치

| 값 | 값 |
| --- | --- |
| docs 경로 | `frontend/docs/` |
| tasks 경로 | `tasks/` |
| plan 접두사 | `fe-` |

## 검증 명령

`implementation-overlay.md` 의 「통합 검증 명령」 을 쓴다.
Codex 줄 댓글의 배지에서 읽은 등급은 [저장소 공통 오버레이](../../.claude/review-fix-overlay.md) 에 따라 분류한다.

## 반복될 지적을 넣을 곳

review-fix 는 후보만 보고하고, 옮기는 일은 docs-consolidate 가 plan 의 `rule-placement.md` 로 한다. 이 저장소에서 고르는 자리는 아래다.

| 넣을 곳 | 고르는 때 |
| --- | --- |
| `frontend/eslint.config.mjs` 규칙이나 `frontend/scripts/check-tailwind-md.mjs` | lint 로 검출할 수 있다 |
| `frontend/CLAUDE.md` 의 「코딩 규칙」, 「금지사항」 | 검사로 막을 수 없다 |
| `frontend/docs/adr/ADR-FNN-{slug}.md` 와 `frontend/docs/adr/INDEX.md` 한 줄 | 라이브러리나 스택 결정이다 |
