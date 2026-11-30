# AGENTS.md

저장소 규칙은 루트 [CLAUDE.md](CLAUDE.md) 와 하위 디렉터리의 `CLAUDE.md` 를 따른다.

## Code Review Rules

<!-- orch-fragment: code-review begin -->
변경 사항을 검토하고 Codex 배지 P0~P3 에 해당하는 지적을 모두 보고한다. P0·P1·P2 는 머지를 막고 P3 은 개선을 권장한다.

| 등급 | 뜻 |
| --- | --- |
| P0 | 비밀값이 이미 노출되거나 운영 데이터가 넓게 손실되는 등 즉시 조치해야 할 결함 |
| P1 | 주요 흐름이 실패하거나 권한 경계가 깨지거나, 운영 서비스가 중단되거나 되돌릴 수 없는 운영 쓰기가 일어나거나, 공개 저장소에 비공개 운영 정보(호스트, 내부 경로, 계정 이름)가 들어가는 등 영향이 큰 결함 |
| P2 | 특정 조건에서 잘못된 결과가 나오거나 중요한 회귀를 검사가 잡지 못하는 등 머지 전에 고쳐야 할 결함 |
| P3 | 가독성, 유지보수 편의, 선택할 수 있는 개선 제안 |

각 지적에는 파일과 줄 번호, 실패하는 상황, 고칠 방향을 한국어로 쓴다. 개선 제안은 실패 상황 대신 무엇이 나아지는지 적는다.

Codex 배지를 달지 못하는 리뷰어는 지적 첫 줄을 등급 표시로 시작한다. 표시는 `🔴 **P0**`, `🟠 **P1**`, `🟡 **P2**`, `🔵 **P3**` 이다.
<!-- orch-fragment: code-review end -->

### 특히 볼 것

- 가족 권한 검사. 백엔드 서비스의 가족 멤버십 검사와 프론트엔드 Server Action 의 권한 검사를 확인한다. 요청으로 받은 가족 ID 나 리소스 ID 로 다른 가족의 자료에 접근할 수 있는지 본다. [ADR-B09](backend/docs/adr/ADR-B09-family-member-roles.md), [ADR-F25](frontend/docs/adr/ADR-F25-server-action-authorization.md)
- 인증과 토큰. JWT 서명·만료·토큰 종류, 세션 갱신과 401 처리, 토큰이 클라이언트 번들이나 로그에 노출되는지를 본다. [백엔드 ADR 목록](backend/docs/adr/INDEX.md), [프론트엔드 ADR 목록](frontend/docs/adr/INDEX.md)
- 금액 계산. 백엔드에서 `BigDecimal` 을 쓰는지, 합계와 비교 및 반올림이 바뀌는 조건에서 결과가 정확한지 본다. [ADR-B07](backend/docs/adr/ADR-B07-bigdecimal-money-handling.md)
- Server Action 경계. Action 에서 인증과 Zod 입력 검증을 하고 Service 에서 API 를 호출하는지, Page 가 Action 을 거치는지 본다. [frontend/CLAUDE.md](frontend/CLAUDE.md)
- 테스트. Server Action 테스트는 `jest.mock` 을 쓴다. 백엔드 테스트는 Service·Repository 모킹과 테스트의 `@Transactional` 사용을 점검한다. 실제 실패를 잡을 수 있는지도 본다. [frontend/CLAUDE.md](frontend/CLAUDE.md), [backend/CLAUDE.md](backend/CLAUDE.md)
- 의존성 업그레이드. 메이저 버전이나 0.x 마이너 버전이 오르면 호환성이 깨지는 변경을 실제 사용처와 대조한다. 함께 올려야 할 패키지와 빌드·배포에 미치는 영향도 본다. 근거가 부족하면 요약에 적는다.

공개 저장소에서 비밀값을 발견하면 리뷰에는 위치와 종류만 쓰고 값은 옮기지 않는다.
