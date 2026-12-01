# 원격 검증

| 선행 조건 | 시점 | 실행 위치 | 명령 | 기대값 |
|---|---|---|---|---|
| 배포 | PR 뒤 | fos-accountbook | `backend/docs/data-schema.md` 의 「이력 보장 시작 시각」 기록 절차 | 쓰기 인스턴스가 모두 새 버전인 것을 확인한 뒤 `expense_history_guarantees` 에 한 줄이 생긴다 |
| 배포 | PR 뒤 | fos-accountbook | 연동 토큰으로 `GET /dashboard/budget-total-as-of`(at 없음), `GET /monthly-goals/{이번 달}`, `GET /monthly-goals/{이번 달}/progress` | 200. 합계 조회는 `tracked: true` 이고 `total` 이 `budget-summary` 의 예산 대상 지출과 같다. 목표는 버전 0 과 빈 항목이다 |
