# plugin 설치 계약

소비자: fos-assistant 의 커넥터 설치기와 연결 화면, 이 플러그인을 직접 띄우는 개발자

fos-assistant 는 이 저장소의 `plugin/` 을 복사하거나 마운트해 manifest, `connector.json`, `skills/` 와 `.mcp.json` 을 읽는다.
이 문서의 경로는 `plugin/` 기준이다.

## connector.json

`connector.json` 은 `schema: 2` 로 MCP 도구별 호출 정책을 선언한다. 입력 칸, 확인 도구, 오류 대응, 말일 정기 작업도 여기서 선언한다.

`tools` 는 원래 MCP 도구 이름마다 `risk` 와 `approval` 을 정한다.

| 도구의 종류 | `risk` / `approval` | 그 밖의 선언 |
| --- | --- | --- |
| 조회와 미리보기 | `READ` / `none` | 없음 |
| 등록과 수정 | `WRITE` / `required` | `outbound: false` |
| 삭제와 월 목표 저장 | `WRITE` / `required` | `outbound: false`, `grant: false` |
| 카드 내역 등록 | `WRITE` / `required` | `outbound: false`, `grant: false`, `attended_only: true` |

- `READ` 가 아니고 `required` 인 도구는 `outbound` 를 선언한다. 이 커넥터의 쓰기 도구는 사용자의 가계부 서비스에 쓰므로 `outbound: false` 다.
- `default_tool_policy: deny` 는 선언되지 않은 도구의 호출을 거절한다. 새 MCP 도구를 추가할 때는 같은 변경에서 `tools` 에 위험도와 승인 방식을 선언해야 한다.
- `grant: false` 는 미리 허락해 두는 대상에서 그 도구를 뺀다.
- `attended_only: true` 는 사람이 있는 실행에서만 그 도구를 부르게 한다. 카드 내역 등록은 새 거래를 묻지 않고 넣으므로 예약 실행에서 부르지 못하게 막는다.
- 확인 도구와 선택지 도구는 `READ/none` 으로 선언해야 한다.

선언은 `required` 지만 비서(fos-assistant)는 돈이 나가는 동작만 사람에게 승인받는다. 그래서 이 커넥터의 쓰기 도구는 부르면 바로 실행되고, 확인은 스킬이 대화에서 받는다.

삭제 도구는 다시 조회한 날짜, 금액, 내용, 카테고리를 인자로 받고, 지출은 반복지출 UUID 도 받는다. 도구는 DELETE 직전 GET 결과와 현재 카테고리 이름을 받은 인자와 대조한다.
불일치하면 DELETE 없이 `ACCOUNTBOOK_DELETE_CONFIRMATION_MISMATCH`(`recheck`)를 반환한다.
백엔드의 지출과 수입 삭제는 행을 지우지 않고 상태를 `DELETED` 로 바꾼다.

월말 리뷰 정기 작업은 조회와 목표 제안까지만 수행한다.

## 서버 실행

사용자별 프로필에 MCP 서버 이름 `accountbook` 을 설치하고 `${CLAUDE_PLUGIN_ROOT}` 를 배포한 plugin 의 절대 경로로 치환한다.
실행 명령은 `bun <plugin-root>/dist/accountbook-mcp.js` 다. 프로필마다 별도 프로세스와 환경 변수로 실행한다.

실행 파일에 의존성이 포함돼 있으므로 설치한 환경에서 `bun install` 을 실행하지 않는다.
소스를 수정한 개발자는 plugin 디렉터리에서 `bun install --frozen-lockfile`, `bun run build` 를 수행하고 실행 파일도 함께 커밋한다. 번들 일치 검사와 설치 없는 stdio 초기화 테스트가 이를 검증한다.

`.mcp.json` 은 Claude Code 형식에 따라 `mcpServers` 객체 아래에 `accountbook` 서버를 둔다.
변수 참조만 두고 토큰과 공인 주소의 실제 값을 넣지 않는다.
서버 env 는 `connector.json` 의 `fields[].env`, `operator_env`, `owner_output_env` 의 합과 같아야 한다.

실행 환경이 열어야 하는 도구는 다음과 같다.

- 가계부 통계에는 결과 파일을 읽어 계산하는 `execute_code` 가 필요하다. 코드 실행 도구가 없는 환경에서는 통계 계산을 제공하지 않는다.
- 화면 가져오기를 쓰려면 실행 환경이 그 에이전트에 사진을 전달하고 이미지를 보는 도구를 열어야 한다. `connector.json` 의 `toolsets: ["vision"]` 과 `attachments: true` 가 그 요청이다.

## 환경 변수

| 이름 | 필수 | 내용 |
| --- | --- | --- |
| `ACCOUNTBOOK_API_BASE_URL` | 예 | `/api/v1` 까지 포함한 공인 HTTPS 주소 |
| `ACCOUNTBOOK_API_TOKEN` | 예 | 사용자별 `fab_` 연동 토큰. 환경 변수로만 전달한다 |
| `ACCOUNTBOOK_OUTPUT_DIR` | 파일 출력 시 | 실행 환경이 지정하는 사용자별 출력 디렉터리. 비어 있으면 파일 출력을 거절한다 |
| `ACCOUNTBOOK_FAMILY_UUID` | 아니요 | 기본 가족 UUID. 비우면 가족 목록으로 선택한다 |

- 서버는 프로필의 환경 변수만 읽으며 `.env` 파일을 탐색하지 않는다.
- 값이 `${` 로 시작하면 치환되지 않은 변수 참조이므로 설정되지 않은 것으로 다룬다.
- 선택 변수는 기본값을 사용한다. 필수 변수가 없거나 형식이 틀려도 서버는 시작해 `initialize` 와 `tools/list` 에 답하고, 도구 호출은 `ACCOUNTBOOK_CONFIG` 오류로 답한다.
- 등록 확인 도구와 승인 실행에는 `ACCOUNTBOOK_OUTPUT_DIR` 가 빈 값으로 전달된다.
- 등록 상태는 메모리에만 두고, 목록 파일만 지정된 출력 디렉터리에 쓴다.
- 연동 토큰은 가계부에서 발급하고 폐기하며, 자동 갱신하거나 파일에 저장하지 않는다.

## 스킬

fos-assistant 는 설치할 때 `skills/` 아래 `SKILL.md` 의 본문을 가계부 전용 에이전트의 지침으로 쓴다.

- 바인딩 설치는 스킬과 `references/` 를 함께 복사한다. 스킬 도구가 없는 옛 설치는 본문만 전달하므로 계산 원칙은 본문에도 둔다.
- 앞머리를 뺀 본문은 8,000자를 넘지 않아야 하고 `skills/` 아래에 심볼릭 링크를 두지 않는다. 어기면 커넥터가 카탈로그에서 빠진다.
- 본문의 길이와 링크 조건은 `scripts/connector-config.test.ts` 가 검사한다.

## 호환

MCP 도구 목록이 바뀐 판을 배포하면 실행 환경이 MCP 서버를 다시 띄워야 새 도구가 보인다. 스킬 본문만 바뀐 판은 연결 확인으로 반영한다.

schema 1 만 받는 기존 대시보드는 schema 2 manifest 를 거절하므로 배포 순서를 지킨다.

1. schema 1 과 2 를 모두 받는 대시보드를 먼저 배포한다.
2. schema 2 manifest 를 반영한다.
3. 연결 확인으로 정책 hook 과 도구 이름 대응 파일을 갱신하고 gateway 를 재시작한다.
4. 관리자 반영 완료 후 연결 상태와 조회 동작을 확인한다.

plugin 형식은 [Claude Code 공식 plugin 참조](https://code.claude.com/docs/en/plugins-reference)를, stdio 구현은 [MCP 공식 TypeScript SDK](https://github.com/modelcontextprotocol/typescript-sdk/tree/v1.x)를 따른다.
