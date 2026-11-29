# fos-accountbook plan 오버레이 (저장소 공통)

`plan` 스킬에 저장소 공통 값을 준다.
하위 프로젝트 전용 규칙은 `frontend/.claude/plan-overlay.md`, `backend/.claude/plan-overlay.md` 가 소유한다.

## 저장소 배치

| 값 | 값 |
| --- | --- |
| docs 경로 | `docs/` |
| tasks 경로 | `tasks/` |
| plan 접두사 | `mono-` |
| ADR 폴더 | `docs/adr` `frontend/docs/adr` `backend/docs/adr` `plugin/docs/adr` |
| ADR 대체 배치 | 폴더 없음(색인으로 구분) |

접두사는 계획이 걸치는 범위로 고른다: 저장소 전체 `mono-`, 프론트엔드 `fe-`, 백엔드 `be-`.
번호는 접두사마다 001 부터 따로 센다.

## plan 번호 조회

```bash
# cwd: <repo root>
# 완료된 계획서는 지우므로 사용한 번호는 git 이력에서 찾는다
node "$SKILL_DIR/scripts/plan_number.ts" --prefix <접두사> | tail -1
gh pr list --state open --json number,headRefName,title --jq '.[] | "\(.headRefName) \(.title)"'
```

`$SKILL_DIR` 는 plan 스킬 번들 경로다. 스킬을 열 때 「Base directory for this skill」 로 나온다.

## 커밋

브랜치 이름, main push 차단, 단일 PR 원칙은 `CLAUDE.md` 의 「Git & PR Conventions」 를 따른다.
docs 변경과 task 파일은 **한 커밋**으로 묶는다. 메시지는 `docs({접두사}plan{N}): {plan 한 줄 요약}` 이다.
