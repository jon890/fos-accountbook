# fos-accountbook docs-audit 오버레이

설치된 `docs-audit` 스킬에 fos-accountbook 특화를 주입한다.

## 저장소 배치

| 값 | 값 |
| --- | --- |
| docs 경로 | `frontend/docs/` |
| tasks 경로 | `tasks/` |
| plan 접두사 | `fe-` |

## 감사 대상

`frontend/CLAUDE.md` 「컨텍스트 문서」 표의 문서다.

```bash
# cwd: frontend
ls docs/*.md docs/features/*/*.md docs/adr/*.md
```

- 백엔드 ADR(`backend/docs/adr/INDEX.md`)과 루트 ADR(`docs/adr/INDEX.md`)은 이 오버레이의 감사 범위가 아니다.
- 문서 간 책임 분리 표는 `plan-overlay.md` 의 「docs 컨벤션」 이, ADR 자명성 점검은 technical-design 스킬의 `adr-rules.md` 가 소유한다.

## ADR 구조

- 결정 하나당 `docs/adr/ADR-FNN-{slug}.md` 파일 하나를 둔다.
- `docs/adr/INDEX.md` 표에 번호, 결정, 상태를 한 줄로 기록한다.
- 파일과 목록의 작성 규칙은 `technical-design-overlay.md` 의 「ADR 표기 중 이 레포에서만 다른 것」 이 소유한다.

## ADR Index 동기화 검증

```bash
# cwd: frontend
python3 ../scripts/check-adr-links.py
```

## 코드 대조

ADR 이 결정한 컴포넌트와 경로가 실제로 있는지는 ADR 마다 grep 한다.
