# ADR-F03: NextAuth v5 JWT 전략

**결정**: JWT 세션 방식, 프로필 정보를 JWT에 캐싱

**이유**:

- 서버 세션(DB) 없이 stateless 인증 가능
- `profile` 정보를 JWT에 캐싱 → 매 요청마다 `/users/me/profile` API 호출 불필요
- 만료 5분 전 자동 갱신으로 UX 중단 없음

**구현 세부사항**:

- JWT에 `backendAccessToken`, `backendRefreshToken`, `profile` 저장
- Access Token: 백엔드 기준 15분 만료
- 갱신 트리거: `token.backendTokenExpiredAt` 기준 5분 전
- 선택한 가족은 세션이 아니라 전용 httpOnly 쿠키에 둔다. 사용자가 가족을 고른 응답만 이 쿠키를 쓰고, 세션을 만들 때 JWT 에 캐싱한 기본 가족보다 앞선다.
  NextAuth 는 모든 응답에서 세션 쿠키를 다시 쓴다. 가족을 세션에만 두면 전환 전에 떠난 요청의 늦은 응답이 이전 가족으로 되돌린다.
  쿠키는 사용자가 고칠 수 있으므로 읽을 때 UUID 형식을 확인하고, 구성원인지는 백엔드가 요청마다 확인한다. 설계는 [선택한 가족을 세션과 나눠 두는 설계](../../../docs/features/family-switch-race/design.md) 가 소유한다.
- Session TTL: 30일, updateAge: 1일

---


