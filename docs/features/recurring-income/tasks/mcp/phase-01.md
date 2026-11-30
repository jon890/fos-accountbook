# Phase 01. MCP 반복 수입 조회와 수정

**Execution profile**: standard

## 목표

가계부 플러그인에서 반복 수입 설정을 확인하고 승인 뒤 수정한다.

**범위 외**: MCP 등록·종료, 운영 배포.

## 컨텍스트

`ApiTokenAccessPolicy`는 HTTP 메서드와 전체 경로를 비교한다. `RecurringIncomeController`의 가족 범위 목록과 부분 수정 경로를 쓴다. `AccountbookTools`의 가족·카테고리 선택과 결과 불명 처리 방식을 재사용한다.

**요구사항**: REQ6

**근거 문서**: `docs/features/recurring-income/spec.md`, `docs/features/recurring-income/design.md`

## 의도 메모

반복 지출과 수입 거래의 기존 도구 계약은 유지한다. 수입 설정의 목록과 수정 응답은 웹 API가 돌려준 일정과 처리 여부를 사용한다.

## 작업 항목

### 1. 연동 토큰

`ApiTokenAccessPolicyTest.java`와 `ApiTokenAuthenticationFilterTest.java`로 확인한다. 가족 범위 목록 GET과 항목 PUT만 허용한다. 발급한 사용자와 웹 JWT가 같은 설정을 조회하며 다른 가족과 등록·종료는 거절되는지 확인한다.

### 2. MCP

`recurring.test.ts`로 MCP 요청과 결과를 검증하고 `connector-config.test.ts`로 승인 정책을 검증한다. 목록과 확인 후 수정을 등록한다. 일정은 REST의 schedule을 쓰고, 이름과 UUID는 가족의 수입 카테고리 목록에서 확인한다. 등록·종료 도구는 제공하지 않는다. 기존 반복 지출과 단건 수입 거래는 회귀 테스트로 확인한다.

### 3. 안내와 배포 파일

연동 토큰 경로와 MCP 계약을 각 책임 문서에 기록하고 번들을 재생성한다.

## 검증

```bash
cd plugin && bun install --frozen-lockfile && bun test && bun run typecheck
cd backend && ./gradlew qualityCheck test --no-daemon --console=plain
python3 scripts/check-adr-links.py
cd frontend && pnpm install --frozen-lockfile && pnpm lint:md
```

## 변경 파일

| 파일 | 변경 |
| --- | --- |
| `backend/src/main/java/com/bifos/accountbook/config/security/ApiTokenAccessPolicy.java` | 수정 |
| `backend/src/test/java/com/bifos/accountbook/config/security/ApiTokenAccessPolicyTest.java` | 수정 |
| `backend/src/test/java/com/bifos/accountbook/config/security/ApiTokenAuthenticationFilterTest.java` | 수정 |
| `plugin/src/tools.ts` | 수정 |
| `plugin/src/recurring.test.ts` | 수정 |
| `plugin/scripts/connector-config.test.ts` | 수정 |
| `plugin/connector.json` | 수정 |
| `plugin/dist/accountbook-mcp.js` | 수정 |
| `plugin/skills/accountbook-api/SKILL.md` | 수정 |
| `plugin/docs/data-schema.md` | 수정 |
| `backend/docs/flow.md` | 수정 |
| `backend/docs/adr/ADR-B18-agent-integration-token.md` | 수정 |
