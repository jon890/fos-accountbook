# fos-accountbook frontend implementation 오버레이

`implementation` 스킬에 프론트엔드 전용 값을 준다. 여기에 없는 값은 루트 `.claude/implementation-overlay.md` 에서 읽는다.

## 저장소 배치

| 값 | 값 |
| --- | --- |
| docs 경로 | `frontend/docs/` |
| tasks 경로 | `tasks/` |
| plan 접두사 | `fe-` |

## 통합 검증 명령

루트 `CLAUDE.md` 의 「Git & PR Conventions」 에 있는 frontend 명령을 쓴다. CI(`frontend-ci.yml`)와 순서가 같다.

- `pnpm build` 는 frontend CI 가 돌리지 않고 main 머지 뒤 이미지 빌드에서 처음 돈다. 라우트, `next.config.ts`, 의존성을 바꾼 phase 는 마지막에 `pnpm build` 를 더 돌린다.
- `lint:md` 는 markdown 안의 Tailwind arbitrary class 위험 패턴을 검출한다(CODE-3).

## 설치

```bash
# cwd: <worktree root>
cd frontend && pnpm install
```

## index.json 스키마

이 저장소가 써 온 `tasks/fe-plan{N}-*/index.json` 형식이다. 코어 예시와 필드 이름이 다르다.

```jsonc
{
  "name": "fe-plan{N}-{slug}",           // 디렉터리명과 일치
  "description": "무엇을 구현하는 plan인지 한 줄 + (있으면) v2 갱신 요약",
  "status": "pending",                   // pending | completed
  "created_at": "2026-07-16",            // YYYY-MM-DD
  "total_phases": 4,                     // phases 배열 길이와 일치
  "related_docs": ["frontend/docs/adr/INDEX.md", "frontend/CLAUDE.md"],
  "phases": [
    {
      "number": 1,                       // 1부터 순차 증가
      "file": "phase-01.md",
      "title": "phase 제목",
      "execution_profile": "standard",   // fast | standard | deep
      "status": "pending"                // pending | completed
    }
  ]
}
```

## 반복 함정 목록

`frontend/.claude/skills/_shared/common-pitfalls.md` 를 쓴다.
critic 과 code-reviewer 는 phase 의 `domain` 태그에 해당하는 `CODE-N` 만 골라 점검한다.
