# fos-accountbook frontend plan 오버레이

`plan` 스킬에 프론트엔드 전용 값을 준다. 여기에 없는 값은 루트 `.claude/plan-overlay.md` 에서 읽는다.

## 저장소 배치

| 값 | 값 |
| --- | --- |
| docs 경로 | `frontend/docs/` |
| tasks 경로 | `tasks/` |
| plan 접두사 | `fe-` |
| 느린 e2e | `frontend/browser/**/*.spec.ts` |

## docs 컨벤션

갱신 대상 문서:

| 내용 유형 | 단일 소스 | 다른 문서 |
|---|---|---|
| 제품 목적 / 범위 / 성공 기준 | `docs/prd.md` | 기능별 요구는 기능 문서 |
| 여러 기능이 지나는 흐름 | `docs/flow.md` | prd 는 목표만, ADR 은 결정만 |
| 화면과 기능 하나의 동작 | `docs/features/<기능>/design.md` | flow 는 링크만 |
| 저장소에서만 쓰는 말 | `docs/glossary.md` | — |
| TypeScript 타입 / 검증 스키마 | `src/types/`, `src/lib/schemas/` 의 코드와 주석 | `docs/data-schema.md` 는 목차만 |
| 폴더 배치 / 의존 방향 / 이름 규칙 | `docs/code-architecture.md` | ADR 은 결정 근거만 |
| 테스트 범위·전략·우선순위 | `docs/testing-strategy.md` | — |
| 기술 결정 근거 (왜) | `docs/adr/ADR-FNN-{slug}.md` 파일 하나와 `docs/adr/INDEX.md` 한 줄 | 다른 docs 는 해당 ADR 파일 링크 |

ADR 파일 이름과 예시는 `frontend/.claude/technical-design-overlay.md` 가 소유한다.

## 검증

- 반복 함정 목록은 `frontend/.claude/skills/_shared/common-pitfalls.md` 의 「작업종류→함정 인덱스」 에서 해당 행만 읽는다.
- `frontend/` 아래 markdown(`docs/`, `.claude/skills/`)은 `pnpm lint:md` 가 Tailwind arbitrary class 위험 패턴을 검출한다. 루트 `tasks/` 는 Tailwind 스캔 범위 밖이다([ADR-F29](../docs/adr/ADR-F29-tailwind-markdown-scan.md)).

## plan / ADR 네이밍

```bash
# cwd: <repo root>
# 완료된 계획서는 지우므로 사용한 번호는 git 이력에서 찾는다
node "$SKILL_DIR/scripts/plan_number.ts" --prefix fe- | tail -1
# 지운 ADR 번호는 다시 쓰지 않으므로 INDEX.md 의 「지운 기록」 도 함께 센다
{ find frontend/docs/adr -maxdepth 1 -name 'ADR-F*.md' | sed -E 's/.*ADR-F([0-9]+)-.*/\1/'; grep -oE '^\| F[0-9]+' frontend/docs/adr/INDEX.md | tr -dc '0-9\n'; } | sort -n | tail -1
gh pr list --state open --json number,headRefName,title --jq '.[] | "\(.headRefName) \(.title)"'
```
