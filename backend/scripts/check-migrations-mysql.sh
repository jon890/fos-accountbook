#!/usr/bin/env bash
# Flyway 마이그레이션을 실제 MySQL 8.4 에 적용하고, 운영과 같은 스키마 검증 모드로 앱이 기동하는지 본다.
# 기동하면 앱을 끄고 같은 DB 에 실제 MySQL 이 필요한 테스트(./gradlew mysqlTest, @Tag("mysql"))를 돌린다.
#
# 테스트는 H2 에서 ddl-auto: create-drop 으로 스키마를 만들어 마이그레이션 SQL 과
# 운영의 ddl-auto: validate 를 검증하지 못한다. 엔티티와 마이그레이션이 어긋나면 운영 기동이 실패한다.
#
# 사용법: backend/scripts/check-migrations-mysql.sh
# 종료 코드: 0 기동과 MySQL 테스트 성공, 1 마이그레이션, 기동 또는 MySQL 테스트 실패, 2 docker 가 없거나 MySQL 이 뜨지 않음, 130 INT, 143 TERM
set -u

BACKEND_DIR="$(cd "$(dirname "$0")/.." && pwd -P)"
CONTAINER="accountbook-migcheck-$$"
DB_PORT="${MIGCHECK_DB_PORT:-13399}"
APP_PORT="${MIGCHECK_APP_PORT:-18089}"
# BSD 와 GNU mktemp 가 함께 받는 형식이다. -t 접두사만 주면 GNU 에서 실패한다
LOG="$(mktemp "${TMPDIR:-/tmp}/accountbook-migcheck.XXXXXX")" || exit 2

cleanup() {
  trap '' INT TERM
  # 이 스크립트의 유일한 백그라운드 작업이다. 기동 전에는 $!가 비어 있다.
  set +u
  local app_pgid=$!
  if [ -n "$app_pgid" ] && kill -TERM -- "-$app_pgid" 2>/dev/null; then
    # Gradle과 앱 JVM이 종료할 시간을 주고, 남은 프로세스가 있으면 같은 그룹만 강제 종료한다.
    for _ in 1 2 3 4 5; do
      kill -0 -- "-$app_pgid" 2>/dev/null || break
      sleep 1
    done
    kill -KILL -- "-$app_pgid" 2>/dev/null
    wait "$app_pgid" 2>/dev/null
  fi
  docker stop "$CONTAINER" >/dev/null 2>&1
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

if ! docker info >/dev/null 2>&1; then
  echo "docker 에 접속할 수 없다" >&2
  exit 2
fi

# backend/docker/compose.yml 과 같은 계정과 서버 collation 을 쓴다
docker run -d --rm --name "$CONTAINER" \
  -e MYSQL_ROOT_PASSWORD=rootpassword -e MYSQL_DATABASE=accountbook \
  -e MYSQL_USER=accountbook_user -e MYSQL_PASSWORD=accountbook_password \
  -p "127.0.0.1:${DB_PORT}:3306" mysql:8.4 \
  --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci >/dev/null || exit 2

ready=""
for _ in $(seq 1 60); do
  if docker exec "$CONTAINER" mysql -uaccountbook_user -paccountbook_password -e "select 1" accountbook >/dev/null 2>&1; then
    ready=1
    break
  fi
  sleep 2
done
if [ -z "$ready" ]; then
  echo "MySQL 이 120초 안에 뜨지 않았다" >&2
  exit 2
fi

URL="jdbc:mysql://localhost:${DB_PORT}/accountbook?useSSL=false&serverTimezone=Asia/Seoul&characterEncoding=UTF-8&allowPublicKeyRetrieval=true"
# Bash의 작업 제어로 이 실행의 Gradle과 JVM을 별도 프로세스 그룹에 둔다.
set -m
# --no-daemon에서도 생길 수 있는 일회용 Gradle JVM이 그룹을 벗어나지 않게 한다.
(cd "$BACKEND_DIR" && export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:+$JAVA_TOOL_OPTIONS }-Dorg.gradle.native=false" && \
  exec ./gradlew bootRun --no-daemon --console=plain \
  --args="--spring.profiles.active=local --server.port=${APP_PORT} --spring.datasource.url=${URL}" >"$LOG" 2>&1) &
APP_PID=$!
set +m

result=1
for _ in $(seq 1 120); do
  if grep -q "Started AccountBookApplication" "$LOG"; then
    result=0
    break
  fi
  if grep -q -E "APPLICATION FAILED|BUILD FAILED|FlywayException|Schema-validation" "$LOG"; then
    break
  fi
  if ! kill -0 "$APP_PID" 2>/dev/null; then
    break
  fi
  sleep 3
done

grep -E "Successfully applied|Schema .* is up to date|Started AccountBookApplication|APPLICATION FAILED|Schema-validation|FlywayException|Caused by" "$LOG" | tail -10
if [ "$result" -ne 0 ]; then
  echo "기동 실패. 전체 로그: $LOG" >&2
  exit "$result"
fi

# 스케줄러가 같은 DB 에 쓰지 않게 앱의 프로세스 그룹을 먼저 끈다.
kill -TERM -- "-$APP_PID" 2>/dev/null
for _ in 1 2 3 4 5 6 7 8 9 10; do
  kill -0 -- "-$APP_PID" 2>/dev/null || break
  sleep 1
done
kill -KILL -- "-$APP_PID" 2>/dev/null
wait "$APP_PID" 2>/dev/null

TEST_LOG="$(mktemp "${TMPDIR:-/tmp}/accountbook-mysqltest.XXXXXX")" || exit 2
if (cd "$BACKEND_DIR" && ./gradlew mysqlTest --no-daemon --console=plain \
  -Paccountbook.mysql.url="$URL" \
  -Paccountbook.mysql.username=accountbook_user \
  -Paccountbook.mysql.password=accountbook_password) >"$TEST_LOG" 2>&1; then
  grep -E "tests completed|BUILD SUCCESSFUL" "$TEST_LOG" | tail -3
else
  grep -E "FAILED|tests completed|BUILD FAILED" "$TEST_LOG" | tail -20
  echo "MySQL 테스트 실패. 전체 로그: $TEST_LOG" >&2
  result=1
fi
exit "$result"
