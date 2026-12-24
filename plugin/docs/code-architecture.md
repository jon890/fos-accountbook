# 코드 구조: 가계부 플러그인

`plugin/` 디렉터리 전체가 Claude Code plugin 하나의 배포 단위다. 이 문서의 경로는 `plugin/` 기준이다.

설치하는 쪽(fos-assistant)이 무엇을 읽는지는 [plugin 설치 계약](contracts/plugin-install.md)이 갖는다.

## 디렉터리 배치

| 폴더 | 넣는 것 | 넣지 않는 것 |
| --- | --- | --- |
| `src/` | MCP 서버와 도구. 입력과 응답 검증, 합계 계산, 기존 기록 대조, 가계부 API 호출. 테스트는 대상 옆에 둔다 | 화면을 읽는 규칙, 사용자에게 묻는 절차 |
| `scripts/` | 번들 빌드, 배포 파일(manifest, 스킬, 번들, 버전)이 서로 맞는지 보는 검사 | 실행 중에 쓰는 코드 |
| `dist/` | 의존성까지 담아 빌드한 실행 파일. 커밋한다 | 손으로 고친 코드 |
| `skills/accountbook-api/` | 단일 스킬의 본문. 화면 읽기, 도구를 부르는 순서, 사용자 확인 | 검증과 계산을 다시 구현한 규칙 |
| `skills/accountbook-api/references/` | 본문이 링크하는 긴 절차와 계산 스크립트 | 스킬 도구가 없어도 지켜야 할 원칙. 본문에 둔다 |
| `docs/contracts/` | 플러그인 밖과 주고받는 계약. MCP 도구의 입력과 결과, 설치 | 내부 구현 설명 |
| `docs/features/` | 플러그인만의 기능 스펙과 설계 | 백엔드나 웹과 함께 바꾸는 기능. 저장소 루트의 `docs/features/` 에 둔다 |
| `docs/adr/` | 기술이나 구조를 고른 이유 | 지금 규칙과 설정 값 |

## 새 파일을 둘 자리

1. 새 MCP 도구는 `src/` 에 둔다. 한 기능의 도구 여럿이 규칙을 함께 쓰면 그 기능의 파일로 나누고 `src/tools.ts` 가 모은다.
2. 도구를 더하면 같은 변경에서 `connector.json` 의 `tools` 에 정책과 설명을 선언하고 [MCP 도구 계약](contracts/mcp-tools.md)을 고친다.
3. 새 화면 종류는 화면 가져오기와 같은 `days` 입력을 만드는 추출 규칙을 스킬에 더한다.
4. 무인 등록 같은 다른 입력 경로는 같은 MCP 도구 위에 더한다. 검증 규칙을 복제하지 않는다.
5. 스킬 절차가 길어지면 `skills/accountbook-api/references/` 로 나눈다. 본문 길이에는 [상한](contracts/plugin-install.md#스킬)이 있다.

## 의존 방향

- `src/server.ts` 는 `src/tools.ts` 를, `src/tools.ts` 는 기능별 도구 파일을, 기능별 도구 파일은 `src/client.ts` 를 import 한다. 반대로 import 하지 않는다.
- 도구 설명은 `src/` 에 적지 않고 `connector.json` 에서 읽는다.
- `scripts/` 는 `src/` 를 import 할 수 있다. `src/` 는 `scripts/` 와 `dist/` 를 import 하지 않는다.
- 스킬은 가계부를 MCP 도구로만 읽고 바꾼다. `src/` 의 파일이나 가계부 API 를 직접 부르지 않는다. 통계만 실행 환경의 코드 실행 도구로 목록 파일을 계산한다.
- 런타임은 Bun 이다. 공식 `@modelcontextprotocol/sdk` 와 `zod` 는 빌드할 때 번들에 담겨 설치한 환경에는 패키지가 필요 없다.
- MCP 도구는 특정 에이전트의 명령줄 도구나 메시지 채널에 의존하지 않는다. 에이전트 실행 환경은 플러그인 밖에서 고른다.

이 방향을 막는 자동 검사는 없다. 소스와 번들의 일치, manifest 와 도구 목록의 일치는 `scripts/` 의 테스트가 막는다.

## 이름 규칙

| 대상 | 규칙 |
| --- | --- |
| 읽기 도구 | `list_`, `get_`, `preview_` 로 시작한다. 서버가 이 접두사로 읽기 전용 표시를 붙인다 |
| 쓰기 도구 | `create_`, `update_`, `delete_`, `submit_`, `confirm_` 으로 시작한다 |
| 오류 코드 | `ACCOUNTBOOK_` 으로 시작한다 |
| 테스트 | `*.test.ts` |

아래 이름과 자리는 설치하는 쪽이 정해진 경로로 읽으므로 바꾸지 않는다.

- `.claude-plugin/plugin.json`, `.mcp.json`: Claude Code plugin 형식이 정한 자리다.
- `connector.json`, `icon.svg`: fos-assistant 가 읽는 연결 선언과 그 선언이 가리키는 아이콘이다.
- `dist/accountbook-mcp.js`: `.mcp.json` 의 실행 명령이 가리킨다.
- `skills/accountbook-api/`: 스킬의 정본이다. 저장소 루트의 `.claude/skills/accountbook-api` 가 이 폴더를 가리키는 링크다.

<!-- 문서 양식: code-architecture -->
