# 월말 지출 리뷰 A1 인수 검증 계획

## 인수 검증 계획

| 요구사항 | 준비 조건 | 실행 절차 | 기대 결과 | 실행 환경 | 실행 담당 | 선행 조건 | 시점 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| REQ3 | 목표가 없는 달, 예산 대상 카테고리 둘 | `MonthlyGoalControllerTest` 의 GET → PUT(버전 0) → GET → PUT(버전 1) → 낡은 버전 PUT | 버전 0·빈 항목, 저장한 항목과 확정한 사람, 버전 2, 409 `MG001` 과 `data` 의 지금 목표, 바뀐 것 없음 | Spring 통합 테스트(H2 MySQL 모드) | worker | 없음 | PR 전 |
| REQ3 | 지난 달, 예산 제외 카테고리, 다른 가족 카테고리, 수입 카테고리, 다른 가족 사용자, 탈퇴 구성원 | `MonthlyGoalControllerTest` 의 거절 사례 | `MG002`, `MG003`, 카테고리 오류, 403. 저장 앞뒤 월 예산과 예산 항목 한도가 같다 | Spring 통합 테스트(H2 MySQL 모드) | worker | 없음 | PR 전 |
| REQ3 | 같은 버전의 저장 둘, 목표 없는 달의 첫 저장 둘 | `SpendingReviewMysqlTest` 의 목표 경합 사례 | 하나만 성공, 다른 하나는 `MG001`, `monthly_goals` 한 줄 | 격리된 MySQL 8.4 컨테이너(`backend/scripts/check-migrations-mysql.sh`) | worker | 없음 | PR 전 |
| REQ4 | 목표 100,000원과 80,000원·80,001원 지출, 목표 0원, 목표 초과, 지운 카테고리 항목, 예산 대상이 아닌 지출 넷 | `MonthlyGoalProgressTest` | `percent` 80·`over80` 거짓, 81·참, 목표 0원 `percent` null, 지운 카테고리 이름 null·`spent` 0, 제외 지출이 빠짐, 카테고리별 합의 합이 예산 합계와 같다 | Spring 통합 테스트(H2 MySQL 모드) | worker | 없음 | PR 전 |
| REQ1 | 보장 시작 시각과 고정 시계, 지출 변경 일곱 종류 | `BudgetTotalAsOfTest` | 앞뒤 시각의 합계가 그때의 값, `at` 없는 값이 예산 합계와 같음, 오프셋 없는·미래 `at` 은 400, 보장 전과 이력 누락은 `tracked: false` | Spring 통합 테스트(H2 MySQL 모드) | worker | 없음 | PR 전 |
| REQ1 | 100원 지출, 독립 연결 두 개 | `SpendingReviewMysqlTest` 의 조회·쓰기 경합 사례(수정, 생성, 삭제) | 먼저 시작한 쓰기의 커밋 뒤 200원·롤백 뒤 100원, 조회가 먼저면 같은 기준 시각 100원·다음 시각 200원 | 격리된 MySQL 8.4 컨테이너(`backend/scripts/check-migrations-mysql.sh`) | worker | 없음 | PR 전 |
| REQ1, REQ3 | 새 마이그레이션 둘 | `backend/scripts/check-migrations-mysql.sh` | 유일 키와 색인 적용, 운영 스키마 검증 기동 성공, 종료 코드 0 | 격리된 MySQL 8.4 컨테이너 | worker | 없음 | PR 전 |
| REQ1, REQ3, REQ4 | 연동 토큰 정책 | `ApiTokenAccessPolicyTest` 와 `backend/docs/flow.md` 대조 | 새 경로 넷 통과, 목표의 다른 메서드와 다른 대시보드 경로 거절, 문서 목록과 같음 | 단위 테스트와 문서 대조 | worker | 없음 | PR 전 |
| REQ1 | 운영 배포 | `remote-verification.md` 의 행 | 이력 보장 시작 시각 기록 뒤 `at` 없는 조회가 `tracked: true` | 운영 | 코디네이터 | 배포 | PR 뒤 |
