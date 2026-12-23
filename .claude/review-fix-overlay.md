# fos-accountbook review-fix 오버레이 (저장소 공통)

## 저장소 배치

| 값 | 값 |
| --- | --- |
| docs 경로 | `docs/` |
| tasks 경로 | `tasks/` |
| plan 접두사 | `mono-` |

## 봇 심각도 표기

코드 리뷰 봇은 GitHub Actions 의 Claude 리뷰이고 작성자는 `github-actions[bot]` 이다.
리뷰 본문은 `**Claude 리뷰**:` 로 시작한다.

- P0, P1, P2 는 줄 댓글이다. 첫 줄의 `🔴 **P0**`, `🟠 **P1**`, `🟡 **P2**` 에서 등급을 읽는다. 머지를 막는다.
- P3 은 줄 댓글 없이 리뷰 본문에 `🔵 **P3**` 로 적힌다. 권장으로 분류한다.

사람이 `@codex review` 로 따로 요청했을 때만 `chatgpt-codex-connector[bot]` 의 댓글을 읽는다.
Codex 줄 댓글은 배지(`![P0 Badge]`~`![P3 Badge]`)에서 등급을 읽는다.

리뷰 기준은 [코드 리뷰 기준](../docs/code-review.md) 을 따른다.

검증 명령과 학습 누적 위치는 바뀐 하위 프로젝트의 오버레이를 따른다.
