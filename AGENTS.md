# AGENTS.md

저장소 규칙은 루트 [CLAUDE.md](CLAUDE.md) 와 하위 디렉터리의 `CLAUDE.md` 를 따른다.

## Code Review Rules

PR 리뷰는 Codex 클라우드 코드 리뷰가 한다. PR 을 Ready 로 올리고 10분이 지나도 Codex 요약 댓글이 없을 때만 `@codex review` 를 한 번 단다.
P1 부터 P5 까지 보고한다. P1 과 P2 는 머지를 막는다.

| 등급 | 뜻 |
| --- | --- |
| 🔴 P1 치명 | 다른 가족의 자료나 비밀값 노출, 데이터 손실, 일반적인 흐름에서 금액 계산 오류, 빌드·기동·마이그레이션 실패 |
| 🟠 P2 높음 | 특정 조건에서 동작 오류나 회귀가 발생하거나 테스트가 중요한 동작을 검증하지 못함 |
| 🟡 P3 보통 | 현재 동작에는 영향이 없는 저장소 규칙 위반이나 유지보수 문제 |
| 🔵 P4 낮음 | 이름이나 주석처럼 읽기 쉬움을 높이는 작은 개선 |
| ⚪ P5 참고 | 선택할 수 있는 개선 제안 |

### 특히 볼 것

- 가족 권한 검사. 백엔드 서비스의 가족 멤버십 검사와 프론트엔드 Server Action 의 권한 검사를 확인한다. 요청으로 받은 가족 ID 나 리소스 ID 로 다른 가족의 자료에 접근할 수 있는지 본다. [ADR-B09](backend/docs/adr/ADR-B09-family-member-roles.md), [ADR-F25](frontend/docs/adr/ADR-F25-server-action-authorization.md)
- 인증과 토큰. JWT 서명·만료·토큰 종류, 세션 갱신과 401 처리, 토큰이 클라이언트 번들이나 로그에 노출되는지를 본다. [백엔드 ADR 목록](backend/docs/adr/INDEX.md), [프론트엔드 ADR 목록](frontend/docs/adr/INDEX.md)
- 금액 계산. 백엔드에서 `BigDecimal` 을 쓰는지, 합계와 비교 및 반올림이 바뀌는 조건에서 결과가 정확한지 본다. [ADR-B07](backend/docs/adr/ADR-B07-bigdecimal-money-handling.md)
- Server Action 경계. Action 에서 인증과 Zod 입력 검증을 하고 Service 에서 API 를 호출하는지, Page 가 Action 을 거치는지 본다. [frontend/CLAUDE.md](frontend/CLAUDE.md)
- 테스트. Server Action 테스트는 `jest.mock` 을 쓴다. 백엔드 테스트는 Service·Repository 모킹과 테스트의 `@Transactional` 사용을 점검한다. 실제 실패를 잡을 수 있는지도 본다. [frontend/CLAUDE.md](frontend/CLAUDE.md), [backend/CLAUDE.md](backend/CLAUDE.md)
- 의존성 업그레이드. 메이저 버전이나 0.x 마이너 버전이 오르면 호환성이 깨지는 변경을 실제 사용처와 대조한다. 함께 올려야 할 패키지와 빌드·배포에 미치는 영향도 본다. 근거가 부족하면 요약에 적는다.

공개 저장소에서 비밀값을 발견하면 리뷰에는 위치와 종류만 쓰고 값은 옮기지 않는다.

### 리뷰 형식

지적이 없으면 Codex 는 `Codex Review: Didn't find any major issues.` 요약 댓글을 남긴다. 머지 관문은 Codex 가 게시한 리뷰 영수증을 확인한다.
지적이 있으면 리뷰 본문을 아래 건수 표로 시작한다. `n` 은 실제 건수로 바꾸고 지적이 없는 등급은 0 으로 쓴다.

| 등급 | 건수 |
| --- | --- |
| 🔴 P1 치명 | n |
| 🟠 P2 높음 | n |
| 🟡 P3 보통 | n |
| 🔵 P4 낮음 | n |
| ⚪ P5 참고 | n |

표 아래 빈 줄 뒤에 다음 형식 중 하나를 꾸밈 없이 한 줄로 쓴다. `N` 은 실제 건수로 바꾼다.

- 차단이 0건이면 `판정: 머지 가능, 차단 N건, 권장 N건`
- 차단이 1건 이상이면 `판정: 반영 필요, 차단 N건, 권장 N건`

차단은 P1 과 P2 의 합이고, 권장은 P3 부터 P5 까지의 합이다.
각 지적에는 파일과 줄 번호, 실패하는 상황(개선 제안이면 개선할 점), 고칠 방향을 한국어로 쓴다.
