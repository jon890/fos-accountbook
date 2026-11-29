# fos-accountbook implementation 오버레이 (저장소 공통)

`implementation` 스킬에 저장소 공통 값을 준다.
검증 명령은 하위 프로젝트 오버레이가 소유한다. index.json 양식은 plan 스킬의 템플릿이 소유한다.

## 저장소 배치

| 값 | 값 |
| --- | --- |
| docs 경로 | `docs/` |
| tasks 경로 | `tasks/` |
| plan 접두사 | `mono-` |

## 작업 공간 준비

기준 브랜치는 `main` 이다.
작업 공간은 orch 가 `worktrees/fos-accountbook/<이름>` 에 지시서의 브랜치로 만들어 둔다. 그 브랜치를 그대로 쓰고, 정리도 orch 가 한다.
의존성 설치는 대상 하위 프로젝트 오버레이의 설치 절을 따른다.

## 에이전트 이름

이 저장소에는 전용 에이전트가 없다. 아래를 스폰한다.

| 역할 | 에이전트 |
| --- | --- |
| critic | `oh-my-claudecode:critic` |
| executor | `oh-my-claudecode:executor` |
| code-reviewer | `oh-my-claudecode:code-reviewer` |
| docs-verifier | `oh-my-claudecode:architect` |

## 브랜치와 PR

`CLAUDE.md` 의 「Git & PR Conventions」 를 따른다.
plan 이 계획을 커밋한 브랜치를 그대로 이어 쓴다. 계획서의 완료 처리와 정리는 orch 가 맡는다.
