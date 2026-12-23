# ADR 목록 (저장소 전체)

저장소 전체 결정은 여기, 프론트엔드는 `frontend/docs/adr/INDEX.md`, 백엔드는 `backend/docs/adr/INDEX.md`, 가계부 플러그인은 `plugin/docs/adr/INDEX.md` 가 소유한다.
새 결정은 파일 하나를 만들고 아래 표에 한 줄을 더한다([ADR-M02](ADR-M02-individual-adr-files.md)).

| 번호 | 결정 | 상태 |
| --- | --- | --- |
| [ADR-M01](ADR-M01-frontend-backend-monorepo.md) | 프론트엔드와 백엔드를 한 저장소로 합친다 | accepted |
| [ADR-M02](ADR-M02-individual-adr-files.md) | ADR 은 결정 하나당 파일 하나로 두고 INDEX 로 찾는다 | accepted |
| [ADR-M03](ADR-M03-accountbook-plugin-in-repo.md) | 가계부 MCP 플러그인을 이 저장소의 plugin/ 에서 관리한다 | accepted |
| [ADR-M04](ADR-M04-codex-cloud-code-review.md) | PR 리뷰를 Codex 클라우드 코드 리뷰로 한다 ([ADR-M05](ADR-M05-claude-pr-review.md) 로 대체) | superseded |
| [ADR-M05](ADR-M05-claude-pr-review.md) | PR 리뷰를 GitHub Actions 의 Claude 가 한다 | accepted |
