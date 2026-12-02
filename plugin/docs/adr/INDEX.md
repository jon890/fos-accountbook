# ADR 목록 (가계부 플러그인)

가계부 플러그인 결정은 여기, 프론트엔드는 `frontend/docs/adr/INDEX.md`, 백엔드는 `backend/docs/adr/INDEX.md`, 저장소 전체는 `docs/adr/INDEX.md` 가 소유한다.
새 결정은 파일 하나를 만들고 아래 표에 한 줄을 더한다([ADR-M02](../../../docs/adr/ADR-M02-individual-adr-files.md)).
번호는 fos-agents 에서 쓰던 번호를 `ADR-P` 접두사로 옮겼다. 빈 번호(P02, P03)는 [ADR-P05](ADR-P05-screenshot-import-as-mcp-tools.md) 가 대체해 지운 결정이다.

| 번호 | 결정 | 상태 |
| --- | --- | --- |
| [ADR-P01](ADR-P01-vision-extraction-deterministic-validation.md) | 이미지 인식 추출과 결정적 검증을 분리한다 | accepted |
| [ADR-P04](ADR-P04-mcp-connector-plugin.md) | 가계부 connector를 MCP plugin으로 배포한다 | accepted |
| [ADR-P05](ADR-P05-screenshot-import-as-mcp-tools.md) | 화면 가져오기는 MCP 도구로 합치고 파일 상태를 두지 않는다 | accepted |
| [ADR-P06](ADR-P06-list-output-file.md) | 목록 파일을 코드로 계산한다 | accepted |
| [ADR-P07](ADR-P07-budget-scope-row-flag.md) | 예산 대상 판정은 플러그인이 행마다 넣고 서버 예산 합계로 대조한다 | accepted |
| [ADR-P08](ADR-P08-server-computed-goal-tools.md) | 목표 대비 진행과 브리핑 줄은 서버가 계산한 값을 도구가 그대로 준다 | accepted |
| [ADR-P09](ADR-P09-publish-plugin-image.md) | 플러그인을 출처 증명을 단 이미지로 게시한다 | accepted |
