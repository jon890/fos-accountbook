# 가계부 플러그인 배포 단위(plugin/)를 /plugin/ 에 담는 이미지다. 실행하지 않고 파일을 꺼내 쓰는 용도라 실행 명령이 없다.
# 게시는 .github/workflows/plugin-ci.yml 이 계약 검증을 통과한 commit 에서 한다. 근거는 docs/adr/ADR-P09-publish-plugin-image.md 다.
FROM scratch
COPY . /plugin/
