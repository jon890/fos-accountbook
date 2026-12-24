# 가계부 플러그인

토스 소비 화면 스크린샷을 가계부 거래 후보로 변환하고 검증한 뒤 등록하는 MCP 플러그인이다.

## 현재 범위

- 이미지 인식을 지원하는 에이전트가 토스 소비 화면을 읽는다.
- MCP 도구가 날짜, 금액, 행 구조와 일별 합계를 검사하고 기존 기록과 대조한다.
- 등록 후보를 미리보기로 보여 준다. 등록은 사용자가 미리보기를 확인하고 등록을 명시한 뒤에 한다.
- 같은 에이전트가 대화로 수입과 지출을 조회하고 수정 후보를 준비한다. 수정은 사용자가 바뀔 내용을 확인한 뒤에 한다.
- 실비 보험금이나 환불로 돌려받은 돈은 원래 지출의 환급액으로 적는다. 합계는 결제 금액에서 환급액을 뺀 금액으로 낸다.
- 기간 합계와 통계는 목록의 파일 출력과 `execute_code` 계산으로 제공한다.
- 월 소비 리포트는 가계부의 예산과 예산 대상 판정을 도구로 읽어 예산 대비 평가와 줄일 금액을 낸다.
- 삭제는 현재 기록을 다시 보여 준 뒤 대화에서 확인받은 뒤 한 건씩 한다.

OCR 엔진 자체를 제공하지 않으며 이미지 입력을 지원하지 않는 실행 환경에서는 실행을 중단한다.
이미지와 거래 후보를 파일로 저장하지 않는다.

## MCP plugin

배포 단위는 이 `plugin/` 디렉터리, plugin 이름은 `fos-accountbook` 0.2.6이다.
에이전트는 단일 `accountbook-api` 스킬을 통해 MCP 도구로 화면 검증과 미리보기, 조회를 한다.
등록·수정·삭제 도구는 부르면 승인 화면 없이 바로 실행된다. 스킬은 사용자가 시켰거나 확인한 것만 부른다.
fos-assistant는 [plugin 설치 계약](docs/contracts/plugin-install.md)과 `connector.json`을 읽고 사용자별 profile에 `accountbook` 서버를 설치한다.
사용자는 가계부 설정에서 발급한 연동 토큰을 fos-assistant에 등록한다.
런타임에는 Bun만 필요하며, 패키지 설치는 빌드하는 개발 환경에서만 수행한다.

### 공식 링크

`connector.json`의 루트 필드로 링크 목적지를 선언한다.

- `link`: [가계부 서비스](https://accountbook.fosworld.co.kr). `link_kind: own`으로 선언하면 연결 카드에 "서비스 열기" 버튼이 표시된다.
- `readme_url`: [가계부 README](https://github.com/jon890/fos-accountbook/blob/main/plugin/README.md). 제품 범위와 사용 방법을 안내하는 문서다.

이 선택 필드를 지원하지 않는 구버전 fos-assistant에서는 링크가 표시되지 않는다. 화면에 링크를 표시하려면 새 카탈로그 reader와 UI가 함께 반영되어야 한다.

각 도구의 상세 설명은 `connector.json`의 `tools.<이름>.description`을 정본으로 삼는다.
MCP의 `tools/list`도 같은 설명을 반환한다. 설명은 기능과 입력, 결과, 주의할 동작을 안내하는 평문이며 승인 정책을 대신하지 않는다.

## 사용 방법

fos-assistant에서는 다음 순서로 쓴다.

1. 가계부 설정에서 연동 토큰을 발급하고 fos-assistant의 연결 화면에 등록한다.
2. 가계부 에이전트와의 대화에 토스 소비 내역 스크린샷을 첨부하고 등록을 요청한다.
3. 에이전트가 보여 주는 미리보기에서 날짜별 합계, 새로 등록할 건수와 건너뛸 건수를 확인한다.
4. 카테고리가 없는 거래는 카테고리를 고르거나 에이전트에게 판단을 맡긴다.
   지출은 `EXPENSE`, 수입은 `INCOME` 목록에서 고른다.
5. 등록을 명시하면 바로 등록되고 저장된 건수가 대화로 온다.

처음 응답은 미리보기에서 멈춘다. 등록을 명시하기 전에는 accountbook API에 쓰지 않는다.

### 스크린샷 찍는 법

- 달력 영역의 일별 수입·지출 요약과 거래 행이 한 화면에 함께 보여야 한다.
- 하루 거래가 한 화면을 넘으면 이어지는 화면을 여러 장 올린다. 두 장에 겹친 행은 한 번만 읽는다.
- 장 사이에 빠진 행이 있으면 합계가 맞지 않아 등록되지 않는다. 에이전트가 빠진 구간을 다시 요청한다.
- 합계가 수입과 지출 모두 화면 요약과 같으면 목록 끝이 보이지 않아도 등록할 수 있다.

### 알아 둘 동작

- 같은 화면을 다시 올려도 같은 거래가 두 번 등록되지 않는다.
- 금액이 회색인 행(내 계좌 사이 이체, 카드 대금 납부)은 토스가 일별 합계에서 뺀 거래라 등록하지 않는다.
- 일별 합계로 검증하므로 그 날짜의 거래 일부만 골라 등록할 수 없다. 소액 적립도 함께 등록된다.
- 가계부에 설명을 다르게 적어 둔 기록은 같은 거래로 알아보지 못한다. 미리보기의 새로 등록할 건수로 확인한다.
- 화면에 연도가 없으면 오늘 날짜를 기준으로 연도를 추정하고 미리보기에 알린다.

2026-10-01에 실제 토스 화면으로 미리보기, 등록과 재전송 시 0건 등록을 확인했다.

### 로컬에서 MCP 서버 실행

로컬에서 MCP 서버를 직접 띄울 때는 `.env.example`의 환경 변수를 전달한다.
환경 변수의 의미는 [plugin 설치 계약](docs/contracts/plugin-install.md#환경-변수)을 따른다.

## 검증

```bash
cd plugin
bun install --frozen-lockfile
bun test
bun run typecheck
bun run build
claude plugin validate .
```

위 명령은 `bun`이 PATH에 있어야 한다. 기본 설치 위치는 `~/.bun/bin`이다.
첫 줄의 의존성 설치를 건너뛰면 `@modelcontextprotocol/sdk`를 찾지 못해 서버 테스트와 번들 일치 검사가 실패한다.

plugin 테스트에는 원본과 배포 번들의 일치 검사, 설치 없는 stdio 초기화 검사와 스킬 본문 길이 검사가 포함된다.
실제 운영 API를 호출하지 않으며 모든 HTTP 호출은 fetch 대역으로 검증한다.

GitHub Actions의 [가계부 플러그인 CI](../.github/workflows/plugin-ci.yml)은 `plugin/` 을 바꾼 main 대상 PR과 main push에서 위 테스트와 타입 검사를 Bun 1.3.14로 실행한다.
SDK 초기화·도구 목록과 manifest 이름·정책, 번들 일치 검사를 포함하며 비밀 값이나 운영 API를 사용하지 않는다.
main push와 수동 실행에서는 검증을 통과한 뒤 `plugin/` 을 `ghcr.io/jon890/fos-accountbook-plugin:<40자리 commit SHA>` 이미지로 게시하고 출처 증명을 붙인다([ADR-P09](docs/adr/ADR-P09-publish-plugin-image.md)).

fos-assistant 체크아웃이 있으면 외부 reader와의 계약도 확인할 수 있다.
아래 검사는 기본적으로 해당 저장소의 `origin/main` Git object만 읽으며 작업 파일과 운영 설정을 바꾸지 않는다.

```bash
python3 plugin/scripts/verify-connector-policy.py --assistant-root <fos-assistant 체크아웃>
```
