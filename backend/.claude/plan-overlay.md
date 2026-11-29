# fos-accountbook backend plan 오버레이

`plan` 스킬에 백엔드 전용 값을 준다. 여기에 없는 값은 루트 `.claude/plan-overlay.md` 에서 읽는다.

## 저장소 배치

| 값 | 값 |
| --- | --- |
| docs 경로 | `backend/docs/` |
| tasks 경로 | `tasks/` |
| plan 접두사 | `be-` |

## docs 컨벤션

문서마다 맡는 내용은 `backend/CLAUDE.md` 의 「컨텍스트 문서」 표가 소유한다.
ADR 은 `docs/adr/ADR-BNN-{slug}.md` 파일 하나와 `docs/adr/INDEX.md` 한 줄로 기록한다.

ADR 예시는 `backend/.claude/technical-design-overlay.md` 가 소유한다.

## 검증

- critic 패턴은 `backend/.claude/skills/_shared/common-critic-patterns.md` 다. 엔드포인트·서비스 phase 마다 스스로 점검한다.
- **Flyway 마이그레이션이나 엔티티 칸을 바꾸는 phase** 는 「검증」 절에 `backend/scripts/check-migrations-mysql.sh` 를 넣는다.
  테스트는 H2 에서 `ddl-auto: create-drop` 으로 스키마를 만들어 마이그레이션 SQL 을 실행하지 않는다.
  운영은 `ddl-auto: validate` 라 엔티티와 마이그레이션이 어긋나면 기동이 실패한다. 이 스크립트가 MySQL 8.4 컨테이너에 마이그레이션을 적용하고 같은 모드로 기동해 본다.

## plan / ADR 네이밍

```bash
# cwd: <repo root>. tasks/ 는 저장소 루트에 있다
node "$SKILL_DIR/scripts/plan_number.ts" --prefix be- | tail -1
find backend/docs/adr -maxdepth 1 -name 'ADR-B*.md' | sed -E 's/.*ADR-B([0-9]+)-.*/\1/' | sort -n | tail -1
gh pr list --state open --json number,headRefName,title --jq '.[] | "\(.headRefName) \(.title)"'
```
