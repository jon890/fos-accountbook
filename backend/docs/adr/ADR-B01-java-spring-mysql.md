# ADR-B01: Java 21 + Spring Boot 3 + MySQL 8.4 LTS

현재 런타임 버전은 [백엔드 README](../../README.md) 를 따른다. 아래는 최초 도입 당시의 결정이다.

**결정**: Java 21 (LTS), Spring Boot 3.x, MySQL 8.4 LTS

**이유**:

- Java 21: Virtual Threads (Project Loom), 향후 성능 개선 기반
- Spring Boot 3: Jakarta EE 10, GraalVM Native 지원
- MySQL 8.4 LTS: 안정성 우선, 널리 사용되는 LTS 버전 채택
- 최신 LTS → 장기 유지보수 가능

---

