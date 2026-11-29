# common-critic-patterns

백엔드 계획의 critic 이 반복해서 지적한 패턴이다. plan 작성자는 계획을 내기 전에 해당 패턴을 스스로 점검한다.

---

## 계획 작성 패턴

### P1. 수치 추측 금지

**Bad**: "약 30개 파일 수정 예정" / "줄 수 100줄 정도 줄어듦"
**Good**: `git diff --stat` 실측 인용

**Why**: critic이 가장 먼저 검증하는 것은 phase가 약속한 수치와 실제 코드 베이스의 일치 여부. 추측은 무조건 REVISE 사유.

**How to apply**: phase 작성 시 모든 수치(파일 수·줄 수·테스트 수·테이블 수)는 명령어로 검증한 결과만 인용. 명령어 자체를 phase 안에 남기면 critic이 재현 가능.

### P2. 파일 범위 부정확

**Bad**: "step2 컴포넌트 전체 수정"
**Good**: `git diff --name-only`로 본 정확한 파일 목록 (또는 phase 안에 `find ... -type f` 명령어 인용)

**Why**: "전체"라는 표현은 critic이 실제 범위를 추적할 수 없게 만든다. 누락 검증 불가능.

**How to apply**: phase의 작업 목록은 파일 경로 단위로 명시. 와일드카드를 쓰려면 명령어로 풀어 검증 가능하게.

### P3. 이전 plan/커밋 상호작용 누락

**Bad**: "X 기능을 추가한다" — 직전 plan과의 관계 무시
**Good**: "최근 10개 커밋(`git log --oneline -10` 인용) 중 plan{N-1}이 도입한 Y 구조를 전제로 X를 추가"

**Why**: 직전 plan이 만든 구조를 모르면 새 plan이 그 구조를 깨거나 중복 작업한다. critic은 main에서 최근 변경을 항상 확인하므로 곧바로 잡힌다.

**How to apply**: phase 컨텍스트 섹션에 최근 관련 커밋 목록을 인용. "이 task가 의존하는 직전 plan/PR" 명시.

### P4. 실행 컨텍스트 모호

**Bad**: `./gradlew test` (어디서?)
**Good**: 모든 Bash 블록 위에 `# cwd: backend` 처럼 저장소 기준 위치 주석

**How to apply**: phase의 모든 Bash 명령 위에 `# cwd:` 주석을 단다. 하위 에이전트가 다른 작업 공간에서 명령을 실행하는 것을 막는다.

### P5. "눈으로 확인" 검증 금지

**Bad**: "구현 후 동작 확인", "응답 정상 확인"
**Good**: 실행 가능한 명령만 (`grep -rn 'pattern' src/`, `./gradlew test --tests "*FooTest*" --no-daemon`, `git diff --stat`)

**Why**: 사람의 "확인"은 phase가 자기완결적으로 검증할 수 없다. critic이 성공 기준을 재현 불가능.

**How to apply**: 성공 기준 섹션의 모든 항목을 grep/test/diff/build 명령으로 표현. 명령 + 기대 출력 명시.

### P7. 새 불변식 도입 시 모든 write 경로 가드 누락

**Bad**: 스키마에 `is_default` 칸 추가 + 일부 경로에만 가드 + UI 가드 누락
**Good**: 새 불변식 도입 phase는 **4면 검사 체크리스트**를 성공 기준에 포함:
1. **Migration**: SQL 백필 + 인덱스 + 제약 (UNIQUE 등)
2. **Repository**: 모든 write 메서드(`create`/`update`/`delete`/`findOrCreate`)에 가드 (또는 동일 트랜잭션에서 보조 row 동시 생성)
3. **Mapper / DTO**: 입력 매퍼가 새 필드를 드랍하지 않는지 (`grep`으로 확인)
4. **UI**: 사용자가 불변식을 깨뜨릴 수 있는 액션(삭제 버튼·수정 폼)에 disable/throw

**Why**: 새 불변식은 쓰기 경로마다 따로 깨진다. 한 표면만 막으면 나머지 표면에서 같은 위반이 회귀 버그로 나온다.

**How to apply**: 불변식이 load-bearing(다른 코드가 이 불변식을 가정하고 동작)이면, 4면 가드를 phase 작업 목록에 명시 항목으로 박는다. critic은 "load-bearing 불변식인가?" 질문을 우선 던진다.

---

## 백엔드 코드 패턴

트랜잭션 경계, Entity 직접 반환, 같은 클래스 안 호출의 AOP 무효는 `backend/CLAUDE.md` 의 「Service 규칙」, 「금지사항」, 「캐시 무효화」 가 소유한다. 엔드포인트와 서비스 phase 에서 그 절을 점검한다.
