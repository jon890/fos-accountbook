# Phase 01. 월 목표 도구와 월말 지출 리뷰

**Execution profile**: standard

## 목표

월말 지출과 목표를 대화에서 조회하고 승인 카드로 목표를 확정한다.

**범위 외**: 브리핑 활성화와 앞 카드 닫기 선언 및 운영 배포.

## 컨텍스트

**요구사항**: REQ1, REQ2, REQ3, REQ4, REQ5, REQ6

**근거 문서**: `docs/features/spending-review/design.md`, `plugin/docs/adr/ADR-P08-server-computed-goal-tools.md`

## 의도 메모

- 가족 경계와 응답 검증은 기존 MCP 도구와 HTTP 클라이언트를 따른다.
- 월 리포트 스크립트의 배분 산식은 월말 리뷰에서도 함께 쓴다.

## 작업 항목

### 1. 목표·진행·이력 합계와 브리핑 도구

가족과 카테고리를 확인하고 409 응답, 정수 원 입력, 서버의 십진수 출력을 지킨다. `monthly-goals.test.ts`로 승인 전 입력 오류, 경합과 재검증, 브리핑 순서와 합계 경계를 확인한다.

### 2. 정기 작업과 승인 정책

`connector.json`에 승인 정책과 말일 작업을 넣고 `connector-config.test.ts`와 비서 검증기로 대조한다.

### 3. 월말 리뷰와 계산

공통 계산 스크립트에 실행 시각별 달, 평소 대비, 당시 합계, 목표 제안을 붙인다. `monthly-report-script.test.ts`에서 기존 리포트와 새 경계를 확인한다.

### 4. 사용자 절차와 결정 기록

참조 문서와 월 리포트 스펙, 플러그인 계약, 배포 순서를 갱신한다.

## 검증

```bash
bun test plugin/src/monthly-goals.test.ts plugin/scripts/connector-config.test.ts plugin/scripts/monthly-report-script.test.ts
cd plugin && bun install --frozen-lockfile && bun test && bun run typecheck
python3 plugin/scripts/verify-connector-policy.py --assistant-root ~/personal/fos-assistant
python3 scripts/check-adr-links.py
cd frontend && pnpm lint:md
```

## 변경 파일

| 파일 | 변경 |
| --- | --- |
| `plugin/src/client.ts` | 수정 |
| `plugin/src/tools.ts` | 수정 |
| `plugin/src/monthly-goals.ts` | 신규 |
| `plugin/src/monthly-goals.test.ts` | 신규 |
| `plugin/connector.json` | 수정 |
| `plugin/dist/accountbook-mcp.js` | 수정 |
| `plugin/scripts/verify-connector-policy.py` | 수정 |
| `plugin/scripts/connector-config.test.ts` | 수정 |
| `plugin/scripts/monthly-report-script.test.ts` | 수정 |
| `plugin/skills/accountbook-api/SKILL.md` | 수정 |
| `plugin/skills/accountbook-api/references/monthly-report.md` | 수정 |
| `plugin/skills/accountbook-api/references/month-end-review.md` | 신규 |
| `plugin/docs/data-schema.md` | 수정 |
| `plugin/docs/code-architecture.md` | 수정 |
| `plugin/docs/features/monthly-report/spec.md` | 수정 |
| `docs/features/spending-review/design.md` | 수정 |

## 인수 검증 계획

| 요구사항 | 준비 조건 | 실행 절차 | 기대 결과 | 실행 환경 | 실행 담당 | 선행 조건 | 시점 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| REQ1, REQ2, REQ4 | 지출 목록과 목표 진행 fixture | 월 리포트 스크립트 테스트 | 리뷰할 달, 평소, 제안, 목표 진행과 합계 차이가 설계와 같다 | 로컬 Bun과 Python | worker | 없음 | PR 전 |
| REQ3 | 가족·카테고리·버전별 fetch 대역 | 월 목표 도구 테스트 | 승인 인자 검증과 낡은 버전 거절, 현재 목표 재조회 | 로컬 MCP 도구 | worker | 없음 | PR 전 |
| REQ5 | 목표 80%, 초과, 목표 0원과 가족 미선택 fixture | 브리핑 도구 테스트 | 서버 판정대로 한 줄 또는 빈 목록 | 로컬 MCP 도구 | worker | 없음 | PR 전 |
| REQ6 | 플러그인과 비서 origin/main | 커넥터 검사기로 예약 선언 수용 확인 | 말일 20시 작업이 카탈로그에 남는다 | 로컬 검증기 | worker | 없음 | PR 전 |
| REQ1, REQ2, REQ3, REQ4, REQ6 | 배포된 비서와 가계부 연결 | 기능 묶음과 사람 계정 왕복 | 말일 발화, 승인과 비교, 예약 변경 확인 | 운영 계정 | 코디네이터 | 배포 | PR 뒤 |
