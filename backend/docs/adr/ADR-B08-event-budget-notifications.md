# ADR-B08: 이벤트 기반 예산 알림

**결정**: 지출 생성·수정 시 Spring ApplicationEvent 발행 → BudgetAlertService 구독

**이유**:

- 지출 저장 로직과 알림 생성 로직 분리 → 단일 책임 원칙
- 트랜잭션 커밋 후 알림 처리 가능 (`@TransactionalEventListener`)
- 향후 비동기 처리(`@Async`) 전환 용이

**알림 타입**: `BUDGET_50_EXCEEDED` (50% 초과) | `BUDGET_80_EXCEEDED` (80% 초과) | `BUDGET_100_EXCEEDED` (100% 초과) | `RECURRING_EXPENSE_CREATED` (반복 지출 자동 생성)

**중복 방지**: 가족의 ACTIVE 구성원마다 수신자 UUID 를 채워 알림을 만들고, 종류에 따라 기준을 나눈다.

- 예산 알림: `(familyUuid, userUuid, type, yearMonth)`. 한 달에 단계별로 하나다.
- 반복 지출 알림: `(familyUuid, userUuid, type, processedDate)`. 등록한 날마다 하나다(사용자 결정 2026-12-24). 한 달에 하나로 두면 5일에 알림을 받은 구성원이 25일에 등록된 지출을 알 수 없다. 날짜는 업무 날짜([ADR-B21](ADR-B21-business-date-asia-seoul.md))이고, 반복 수입 알림([ADR-B29](ADR-B29-recurring-income-notification.md))과 같은 유일 키가 중복을 막는다. 같은 날 다시 실행하면 첫 알림을 그대로 둔다.

---

