# ADR 목록 (저장소 전체)

저장소 전체 결정은 여기, 프론트엔드는 `frontend/docs/adr/INDEX.md`, 백엔드는 `backend/docs/adr/INDEX.md`, 가계부 플러그인은 `plugin/docs/adr/INDEX.md` 가 소유한다.
새 결정은 파일 하나를 만들고 아래 표에 한 줄을 더한다([기록을 두는 방법](#기록을-두는-방법)).

| 번호 | 결정 | 상태 |
| --- | --- | --- |
| [ADR-M01](ADR-M01-frontend-backend-monorepo.md) | 프론트엔드와 백엔드를 한 저장소로 합친다 | accepted |
| [ADR-M03](ADR-M03-accountbook-plugin-in-repo.md) | 가계부 MCP 플러그인을 이 저장소의 plugin/ 에서 관리한다 | accepted |
| [ADR-M04](ADR-M04-codex-cloud-code-review.md) | PR 리뷰를 Codex 클라우드 코드 리뷰로 한다 ([ADR-M05](ADR-M05-claude-pr-review.md) 로 대체) | superseded |
| [ADR-M05](ADR-M05-claude-pr-review.md) | PR 리뷰를 GitHub Actions 의 Claude 가 한다 | accepted |

## 기록을 두는 방법

결정 하나에 파일 하나를 둔다. 파일 이름은 `ADR-<접두어><두 자리 번호>-<영문 슬러그>.md` 다. 프론트엔드, 백엔드, 플러그인의 ADR 도 같다.

한 파일에 모두 적던 때는 결정 하나를 확인하려고 600줄 넘는 파일을 읽어야 했다. 같은 날 세운 계획들이 모두 그 파일 끝에 결정을 더해 머지 충돌도 났다(2026-09-30).

파일을 나눌 때 번호는 새로 매기지 않았다. 코드 주석, 커밋, PR 본문이 번호로 가리키고 있어서다.

## 지운 기록

여기에는 기술이나 구조를 고른 기록만 둔다. 문서를 쓰는 규칙만 적은 M02 는 2026-12-25 에 지웠다.

지운 본문은 [커밋 3bee08c8](https://github.com/jon890/fos-accountbook/tree/3bee08c8f6ff33b36e34445e494f2108d06ccb86/docs/adr) 에서 볼 수 있다. M01 에서 덜어 낸 규칙도 같은 커밋에 있다. 지운 번호는 다시 쓰지 않는다.

| 지운 번호 | 결정 | 옮긴 자리 |
| --- | --- | --- |
| M02 | ADR 은 결정 하나당 파일 하나로 두고 INDEX 로 찾는다 | [기록을 두는 방법](#기록을-두는-방법) |
