# ADR-M03: 가계부 MCP 플러그인을 이 저장소의 plugin/ 에서 관리한다 (2026-11-29)

- **status**: `accepted`
- **결정**: 외부 에이전트가 가계부 API 를 부르는 MCP 플러그인을 루트 `plugin/` 에 둔다.
    - 코드, 스킬, 빌드한 실행 파일은 `plugin/` 바로 아래, 문서는 `plugin/docs/`, 결정은 `plugin/docs/adr/` 의 `ADR-P` 가 소유한다.
    - 옛 저장소(fos-agents)의 커밋 이력은 `git filter-repo` 로 경로를 바꿔 merge commit 으로 합친다. [ADR-M01](ADR-M01-frontend-backend-monorepo.md) 의 백엔드 이관과 같은 방식이라, 이 PR 도 merge commit 으로만 머지한다.
- **맥락**: 플러그인은 fos-agents 저장소의 `accountbook/` 에 있었다. 사용자가 fos-agents 를 없애기로 했다(2026-11-24).
  플러그인은 가계부 API 계약(연동 토큰이 통과하는 경로, 응답 칸, 카테고리 종류)을 그대로 따라간다. 월 소비 리포트(2026-11-02)도 백엔드 응답과 플러그인 도구를 두 저장소의 PR 로 나눠 바꿨다.
- **대안 기각**:
    - 다른 에이전트 저장소(fos-assistant)로 옮김: 플러그인을 읽는 쪽과 API 를 만드는 쪽이 갈라진 채로 남아 API 변경이 여전히 두 PR 로 나뉜다.
    - 이력 없이 파일만 복사: fos-agents 를 지운 뒤 `git log`, `git blame` 으로 바뀐 이유를 볼 수 없다.
- **결과**:
    - 얻는 것: API 와 플러그인을 함께 바꾸는 변경을 PR 하나에서 검토한다. 플러그인 계약 검사(`plugin-ci`)도 같은 저장소에서 돈다.
    - 감당할 것: Bun 이라는 도구가 하나 더 생긴다(버전은 CI 와 같은 1.3.14). 플러그인을 설치하는 실행 환경이 이 저장소 checkout 의 `plugin/` 을 읽게 되며, 설치 자리 전환은 그 실행 환경 쪽에서 한다.
- **적용 범위**: `plugin/`, 루트 `.claude/skills/accountbook-api` 링크, `.github/workflows/plugin-ci.yml`, ADR 링크 검사(`plugin/docs/adr`).
