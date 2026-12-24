# docs-audit 오버레이 — fos-accountbook-backend

설치된 `docs-audit` 스킬에 fos-accountbook-backend 특화를 주입한다. 코어에 없는 항목만 채운다.

## 저장소 배치

| 값 | 값 |
| --- | --- |
| docs 경로 | `backend/docs/` |
| tasks 경로 | `tasks/` |
| plan 접두사 | `be-` |

## docs 구조

ADR 은 `docs/adr/ADR-BNN-{slug}.md` 파일 하나와 `docs/adr/INDEX.md` 표 한 줄로 기록한다.

문서마다 맡는 내용은 `backend/CLAUDE.md` 의 「컨텍스트 문서」 표가 소유한다.

대상 파일 수집 명령:

```bash
# cwd: backend
ls docs/*.md docs/adr/*.md docs/features/*/*.md CLAUDE.md .claude/implementation-overlay.md .claude/docs-audit-overlay.md .claude/plan-overlay.md
```

## ADR Index 동기화

INDEX 와 결정별 파일의 대조는 코어가 돌리는 `adr-docs.ts check` 가 맡는다. 링크는 앵커 없이 파일로 연결한다.
docs CI 와 같은 로컬 검사 명령은 루트 `CLAUDE.md` 가 소유한다.

## 부패 (A축) 검사 grep — 레포 특화 대상

- **엔티티 ↔ `data-schema.md`**: `src/main/java/com/bifos/accountbook/*/domain/entity/*.java` 와 `docs/data-schema.md` 의 「저장 형식 목차」 대조. 목차에 없는 엔티티와 없어진 파일로 가는 링크를 찾는다.
- **허용 목록 ↔ `docs/features/api-tokens/design.md`**: `ApiTokenAccessPolicy` 의 경로와 「여는 범위」 표가 맞는지.
- **삭제된 식별자 잔존 검사**:

```bash
# cwd: backend
# ADR 이 "제거"라고 명시한 클래스/필드명이 src/ 에 실제로 없는지 역검증 (수동 대조 — 자동 grep 은 이름 뽑아서 실행)
grep -n "제거" docs/adr/ADR-B*.md
```
