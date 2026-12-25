# ADR-B08: 이벤트 기반 예산 알림

**현재 규칙의 원본**: 이벤트와 예산 알림의 단계는 [주요 흐름](../flow.md#이벤트), 반복 지출 알림의 중복 방지는 [반복 지출 설계](../features/recurring-expense/design.md#자동-기록-알림)

**결정**: 지출 생성·수정 시 Spring ApplicationEvent 발행 → BudgetAlertService 구독

**이유**:

- 지출 저장 로직과 알림 생성 로직 분리 → 단일 책임 원칙
- 트랜잭션 커밋 후 알림 처리 가능 (`@TransactionalEventListener`)
- 향후 비동기 처리(`@Async`) 전환 용이

**납부 예정 알림은 이벤트로 보내지 않는다 (2026-12-25, [스펙](../../../docs/features/fixed-cost-cycles/spec.md) REQ6, [설계](../../../docs/features/fixed-cost-cycles/design.md#매일-실행) DECISION16)**: 매일 실행이 자동 기록을 마친 뒤 가족마다 한 트랜잭션에서 보낸 표시와 알림을 함께 저장한다. 커밋 뒤 이벤트로 나누면 표시만 남고 알림이 빠질 때 다시 보낼 수 없다. 함께 취소되면 예정일 전의 다음 실행이 다시 보낸다.

---
