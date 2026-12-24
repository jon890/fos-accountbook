# 주요 흐름: 가계부 플러그인

플러그인의 모든 흐름은 같은 세 자리를 지난다. 에이전트가 스킬을 따라 사용자와 대화하고, MCP 도구가 검증하고, 가계부 API 가 저장한다.

에이전트는 화면에서 거래를 읽고 사용자의 확인을 받지만 등록할 수 있는지는 판정하지 않는다. 그 판정은 MCP 도구가 한다([ADR-P01](adr/ADR-P01-vision-extraction-deterministic-validation.md)). 카드 내역만 가계부 API 가 판정하고 저장한다.
폴더별 책임은 [구조 문서](code-architecture.md#디렉터리-배치)에 있다.

## 주요 상호작용

### 토스 화면 가져오기

```mermaid
sequenceDiagram
  actor U as 사용자
  participant A as 에이전트(스킬)
  participant T as MCP 도구
  participant B as 가계부 API
  U->>A: 토스 소비 화면과 등록 요청
  A->>A: 날짜, 일별 요약, 거래 행 읽기
  A->>T: preview_screenshot_import
  T->>B: 카테고리와 그 날짜의 기존 기록 조회
  T-->>A: 묶음 ID, 차단 사유, 새로 등록할 거래
  A-->>U: 미리보기
  U->>A: 등록 명시
  A->>T: submit_screenshot_import(같은 내용, 묶음 ID)
  T->>B: 다시 검증하기 위해 기존 기록 조회
  T->>B: 새로 등록할 지출의 결제수단 추가
  T->>B: 아직 등록되지 않은 거래만 차례로 등록
  T-->>A: 등록 결과
  A-->>U: 등록 건수
```

미리보기 도구는 조회만 한다. 등록 도구는 미리보기와 같은 검증을 처음부터 다시 하고, 그 사이 내용이나 기존 기록이 달라졌으면 등록하지 않는다.

차단 사유가 있으면 다시 읽거나 사용자에게 확인한 뒤 미리보기를 다시 만든다. 새로 등록할 거래가 없으면 모두 등록된 상태라고 알리고 끝낸다.

### 대화로 기록 관리

```mermaid
sequenceDiagram
  actor U as 사용자
  participant A as 에이전트(스킬)
  participant T as MCP 도구
  participant B as 가계부 API
  U->>A: 조회, 등록, 수정, 삭제 요청
  A->>T: 가족과 카테고리 조회
  T->>B: 조회
  A->>T: 대상이나 같은 날짜의 기록 조회
  T->>B: 조회
  A-->>U: 현재 기록과 바꿀 내용
  U->>A: 확인
  A->>T: 쓰기 도구 한 번 호출
  T->>B: 등록, 수정, 삭제
  T-->>A: 결과 또는 오류 코드
  A-->>U: 결과 안내
```

쓰기 도구는 부르면 승인 화면 없이 바로 실행된다. 그래서 확인은 스킬이 대화에서 받는다.

삭제 도구는 지우기 직전에 기록을 다시 읽어, 사용자가 확인한 값과 다르면 지우지 않는다.

### 통계와 리포트

에이전트는 기간 전체의 거래를 목록 파일로 받아 코드 실행으로 계산한다([ADR-P06](adr/ADR-P06-list-output-file.md)). 예산은 서버 값을 도구로 읽어 파일 계산과 대조한다([ADR-P07](adr/ADR-P07-budget-scope-row-flag.md)).

목표 대비 진행과 특정 시각의 예산 합계는 서버가 계산한 값을 그대로 쓴다([ADR-P08](adr/ADR-P08-server-computed-goal-tools.md)). 월말 리뷰의 평소 금액과 목표 제안은 월 리포트와 같은 계산 스크립트가 낸다.

## 상세 설계

| 다루는 것 | 문서 |
| --- | --- |
| 화면 읽기, 사용자 확인, 오류별 대응 절차 | [accountbook-api 스킬](../skills/accountbook-api/SKILL.md) |
| 화면 가져오기의 입력, 차단 사유, 중복 대조, 부분 실패 | [화면 가져오기 계약](contracts/screenshot-import.md) |
| 카드 내역의 분류, 등록과 취소 | [카드 거래 가져오기 설계](../../docs/features/card-transaction-import/design.md) |
| 카드 내역 도구의 오류와 다시 보내기 | [카드 거래 가져오기 계약](contracts/card-transactions.md) |
| 나머지 도구의 입력과 결과, 오류 코드 | [MCP 도구 계약](contracts/mcp-tools.md) |
| 월 리포트의 절차, 실패 대응과 계산 규칙 | [월 소비 리포트 스펙](features/monthly-report/spec.md) |
| 월말 리뷰와 월 목표 | [월말 지출 리뷰 설계](../../docs/features/spending-review/design.md) |
| 반복 수입 | [반복 수입 설계](../../docs/features/recurring-income/design.md) |
| 고정비의 납부 주기와 확인 기록 | [고정비 납부 주기 설계](../../docs/features/fixed-cost-cycles/design.md) |
| 지출 환급액 | [지출 환급액 설계](../../docs/features/expense-reimbursement/design.md) |
| 지출의 결제수단 | [결제수단 설계](../../docs/features/payment-method/design.md) |

## 공통 상태와 실패 처리

- MCP 서버는 사용자별 프로필마다 별도 프로세스로 돈다. 토큰과 기본 가족을 공유하지 않는다.
- 쓰기 요청에는 자동 재시도가 없다. 네트워크 오류나 서버 오류로 결과를 모르면 다시 부르기 전에 내역을 조회해 확인한다. 카드 내역 등록만 서버가 같은 거래를 한 번만 저장하므로 같은 입력을 그대로 다시 보낸다.
- 수입과 지출의 수정과 삭제에는 동시 수정 잠금이나 멱등 키가 없다. 확인하는 사이 다른 요청이 같은 기록을 바꿀 수 있어, 스킬이 확인받기 직전에 현재 기록을 다시 조회한다. 월 목표만 서버 버전으로 낡은 저장을 막는다.
- 오류 코드의 뜻은 [MCP 도구 계약](contracts/mcp-tools.md#오류)이 갖는다.

<!-- 문서 양식: flow -->
