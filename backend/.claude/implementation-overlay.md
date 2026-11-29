# fos-accountbook backend implementation 오버레이

`implementation` 스킬에 백엔드 전용 값을 준다. 여기에 없는 값은 루트 `.claude/implementation-overlay.md` 에서 읽는다.

## 저장소 배치

| 값 | 값 |
| --- | --- |
| docs 경로 | `backend/docs/` |
| tasks 경로 | `tasks/` |
| plan 접두사 | `be-` |

## 통합 검증 명령

`backend/CLAUDE.md` 의 「Commands」 에 있는 통합 검증 명령을 쓴다.

## common-pitfalls 경로

critic 과 code-reviewer 는 `backend/.claude/skills/_shared/common-critic-patterns.md` 를 점검 대상으로 쓴다.

## docs-verifier 검증 관점 (architect 위임 시 전달)

전용 도메인 에이전트가 없으므로, `oh-my-claudecode:architect` 스폰 시 아래 항목을 프롬프트에 명시한다:

1. `docs/adr/INDEX.md` 결정사항 위반 여부 (특히 상황별 필수 ADR — `CLAUDE.md` "상황별 ADR 필수 참조" 표).
2. 한국어 발음 표기 식별자 금지. 레이어 규칙과 `@Data` 금지는 ArchUnit, Checkstyle 이 막는다.
3. 문서 부패 — 제거·변경된 기능이 `docs/*.md` 에 dead reference 로 남아 있는지 `grep -rn`.

## worktree 직후 환경 setup

`gradle-wrapper.jar` 가 없으면 루트 `CLAUDE.md` 의 wrapper 생성 명령을 먼저 실행한다.

```bash
# cwd: backend
./gradlew dependencies --no-daemon
docker compose -f docker/compose.yml up -d   # 로컬 MySQL — 테스트는 H2 in-memory 사용이라 선택
```
