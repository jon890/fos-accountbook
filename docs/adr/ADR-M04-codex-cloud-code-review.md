# ADR-M04: PR 리뷰를 Codex 클라우드 코드 리뷰로 한다 (2026-11-29)

- **status**: `superseded`. 현재 리뷰 방식은 [ADR-M05](ADR-M05-claude-pr-review.md) 가 정한다.
- **결정**: Codex 클라우드 코드 리뷰가 저장소의 PR 을 리뷰한다. 리뷰 기준과 판정 형식은 [AGENTS.md 의 Code Review Rules](../../AGENTS.md#code-review-rules) 에 뒀다.
- **맥락**: Claude 자동 리뷰는 2026-11-19 12:53 이후 모델 응답이 없어 계속 실패했다. fos-home-infra 와 gersang-lab 에서 쓰는 Codex 클라우드 리뷰를 도입해 리뷰 지적과 반영 결과를 하나의 리뷰 흐름에서 관리한다.
- **결과**: 머지 관문은 현재 PR HEAD 의 Codex 리뷰 영수증을 확인한다. P0·P1·P2 지적이 남아 있으면 머지를 막고 P3 은 권장으로 다룬다.
- **대체**: 프론트엔드의 [ADR-F11](../../frontend/docs/adr/ADR-F11-ci-code-review.md) 과 백엔드의 [ADR-B14](../../backend/docs/adr/ADR-B14-ci-code-review.md) 를 대체한다.
