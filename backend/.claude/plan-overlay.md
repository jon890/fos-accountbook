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

### 채워진 ADR 예시

구조 뼈대와 넣지 않을 것의 단일 소스는 코어 `task-create.md` 의 「ADR 구조 템플릿」이다.
여기서는 그 뼈대를 어느 수준으로 채우는지를 이 레포의 실제 ADR 로 보여준다.
뼈대만 보고 쓰면 항목마다 분량과 구체성이 매번 달라지므로, 새 ADR 을 쓰기 전에 아래를 먼저 읽고 그 수준을 맞춘다.
예시 본문을 이 문서에 복제하지 않는다. 복제본은 원본이 바뀔 때 낡는다.

아래 ADR 은 [`docs/adr/INDEX.md`](../docs/adr/INDEX.md) 목록에서 찾는다.

| 무엇을 보려면 | 어느 ADR |
| --- | --- |
| 대안 기각을 어느 수준으로 쓰나 | ADR-B12 — Quartz 를 왜 쓰지 않았는지를 테이블 수와 가용성 정책으로 나눠 각각 한 줄로 남긴다 |
| 라이브러리 고유 함정을 어떻게 남기나 | ADR-B15 — H2 가 MySQL 예약어를 검증하지 못한 관찰과 재발 지점만 담고 구현은 코드에 맡긴다 |
| 트레이드오프를 어떻게 쓰나 | ADR-B13 — 감수한 제약과 사용자에게 안내할 우회 방법을 짝지어 적는다 |
| 적용 범위를 어떻게 한정하나 | ADR-B15 — 어느 버전부터 적용하고 이미 적용된 분은 왜 건드리지 않는지 적는다 |

기존 ADR-B01 부터 ADR-B16 까지 16건은 코어의 `맥락` 과 `대안 기각` 을 `이유` 한 항목으로 합쳐 쓴다.
새 ADR 은 코어 뼈대를 따른다. 기존 16건을 코어 절 이름으로 옮길지는 별도 판단으로 남긴다.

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
