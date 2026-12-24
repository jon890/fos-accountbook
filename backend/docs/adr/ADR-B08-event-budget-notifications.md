# ADR-B08: 이벤트 기반 예산 알림

**결정**: 지출 생성·수정 시 Spring ApplicationEvent 발행 → BudgetAlertService 구독

**이유**:

- 지출 저장 로직과 알림 생성 로직 분리 → 단일 책임 원칙
- 트랜잭션 커밋 후 알림 처리 가능 (`@TransactionalEventListener`)
- 향후 비동기 처리(`@Async`) 전환 용이

**알림 타입**: `BUDGET_50_EXCEEDED` (50% 초과) | `BUDGET_80_EXCEEDED` (80% 초과) | `BUDGET_100_EXCEEDED` (100% 초과) | `RECURRING_EXPENSE_CREATED` (반복 지출 자동 생성) | `RECURRING_EXPENSE_DUE` (고정비 납부 예정)

**중복 방지**: 가족의 ACTIVE 구성원마다 수신자 UUID 를 채워 알림을 만들고, 종류에 따라 기준을 나눈다.

- 예산 알림: `(familyUuid, userUuid, type, yearMonth)`. 한 달에 단계별로 하나다.
- 반복 지출 알림: `(familyUuid, userUuid, type, processedDate)`. 등록한 날마다 하나다(사용자 결정 2026-12-24). 한 달에 하나로 두면 5일에 알림을 받은 구성원이 25일에 등록된 지출을 알 수 없다. 날짜는 업무 날짜([ADR-B21](ADR-B21-business-date-asia-seoul.md))이고, 반복 수입 알림([ADR-B29](ADR-B29-recurring-income-notification.md))과 같은 유일 키가 중복을 막는다. 같은 날 다시 실행하면 첫 알림을 그대로 둔다.
- 고정비 납부 예정 알림: 설정마다 보낸 납부 달을 남겨 납부 달마다 한 번만 알리고, 알림은 `(familyUuid, userUuid, type, processedDate)` 로 보낸 날마다 하나로 묶는다. 같은 날 알릴 항목이 늘면 메시지만 고치고 읽음 상태는 그대로 둔다.

**납부 예정 알림은 이벤트로 보내지 않는다 (2026-12-25, [스펙](../../../docs/features/fixed-cost-cycles/spec.md) REQ6, [설계](../../../docs/features/fixed-cost-cycles/design.md#매일-실행) DECISION16)**: 매일 실행이 자동 기록을 마친 뒤 가족마다 한 트랜잭션에서 보낸 표시와 알림을 함께 저장한다. 커밋 뒤 이벤트로 나누면 표시만 남고 알림이 빠질 때 다시 보낼 수 없다. 함께 취소되면 예정일 전의 다음 실행이 다시 보낸다. 항목 이름은 알림에만 적고 로그에는 이름과 금액을 남기지 않는다.

---

