import assert from "node:assert/strict";
import { existsSync, readFileSync } from "node:fs";
import test from "node:test";
import {
  LIGHT_VERSION_LINES,
  isLight,
  lastMark,
  modelsUsed,
  needsModel,
  openThreads,
  skipReason,
} from "../claude-review.ts";
import { parseDiff } from "../lib/review-range.ts";

const workflow = readFileSync(".github/workflows/claude-review.yml", "utf8");
const [modelJob, publishJob] = workflow
  .split(/^ {2}model:\n/m)[1]
  .split(/^ {2}publish:\n/m);
const marked = (sha: string) =>
  `<!-- claude-review {"reviewed":"${sha.repeat(40)}","settled":[1]} -->`;

const file = (path: string, ...rows: string[]) =>
  parseDiff(
    [
      `diff --git a/${path} b/${path}`,
      `--- a/${path}`,
      `+++ b/${path}`,
      `@@ -1,${rows.filter((r) => r[0] !== "+").length} +1,${rows.filter((r) => r[0] !== "-").length} @@`,
      ...rows,
      "",
    ].join("\n"),
  );
const bump = (name = "grafana/grafana") => [
  `-    image: ${name}:1.0.0@sha256:aaa`,
  `+    image: ${name}:1.0.1@sha256:bbb`,
];

test("문서만 바꾼 PR 은 가볍게 리뷰한다", () => {
  assert.ok(isLight(file("docs/a.md", "+글"), []));
  assert.ok(!isLight([...file("docs/a.md", "+글"), ...file("a.sh", "+rm")], []));
});

test("같은 이미지의 태그만 올린 작은 PR 은 가볍게 리뷰한다", () => {
  assert.ok(isLight(file("backend/docker/compose.yml", ...bump()), []));
  assert.ok(
    isLight(
      file("frontend/Dockerfile", "-FROM node:24.1@sha256:a", "+FROM node:24.2@sha256:b"),
      [],
    ),
  );
});

test("이미지를 바꾸거나 다른 줄을 함께 고친 PR 은 가볍게 리뷰하지 않는다", () => {
  const compose = "backend/docker/compose.yml";
  const swapped = ["-    image: grafana/grafana:1", "+    image: other/grafana:1"];
  assert.ok(!isLight(file(compose, ...swapped), []));
  assert.ok(!isLight(file(compose, ...bump(), "+    privileged: true"), []));
  assert.ok(!isLight(file("scripts/a.sh", ...bump()), []));
  const many = Array.from({ length: LIGHT_VERSION_LINES }, () => bump()).flat();
  assert.ok(!isLight(file(compose, ...many), []));
});

test("확인할 앞 지적이 있거나 볼 변경이 없으면 가볍게 리뷰하지 않는다", () => {
  const thread = { id: 1, url: "", path: "a.md", line: 1, resolved: true, body: "", replies: [] };
  assert.ok(!isLight(file("a.md", "+글"), [thread]));
  assert.ok(!isLight([], []));
});

test("볼 변경이 없어도 확인하지 않은 닫힌 지적이 있으면 모델을 부른다", () => {
  const thread = (resolved: boolean) => ({
    id: 1,
    url: "",
    path: "a.ts",
    line: 1,
    resolved,
    body: "",
    replies: [],
  });
  assert.equal(needsModel(0, []), false);
  assert.equal(needsModel(0, [thread(false)]), false);
  assert.equal(needsModel(0, [thread(true)]), true);
  assert.equal(needsModel(1, []), true);
});

test("지난 리뷰 기록은 우리 봇의 가장 최근 것만 믿는다", () => {
  const by = (login: string, body: string) => ({ user: { login }, body });
  const bot = "github-actions[bot]";
  assert.equal(lastMark([by("someone", marked("a"))]), null);
  assert.equal(
    lastMark([
      by(bot, marked("a")),
      by(bot, marked("b")),
      by(bot, "끝까지 못 본 리뷰"),
      by("someone", marked("c")),
    ])?.reviewed,
    "b".repeat(40),
  );
});

test("앞 지적은 우리 봇의 스레드만 보고(이름이 같은 사용자는 제외), 닫힌 뒤 확인까지 끝난 것은 뺀다", () => {
  const comment = (
    id: number,
    login: string,
    authorAssociation: string,
    __typename = "User",
  ) => ({
    databaseId: id,
    url: "",
    body: "글",
    author: { login, __typename },
    authorAssociation,
  });
  const node = (
    id: number,
    login: string,
    isResolved: boolean,
    type = "Bot",
  ) => ({
    isResolved,
    path: "a.ts",
    line: 1,
    comments: {
      nodes: [
        comment(id, login, "NONE", type),
        comment(90, "owner", "OWNER"),
        comment(91, "stranger", "NONE"),
        comment(93, "github-actions", "NONE"),
        comment(92, "stranger", "CONTRIBUTOR"),
      ],
    },
  });
  const threads = openThreads(
    [
      node(1, "github-actions", true),
      node(2, "github-actions", true),
      node(3, "github-actions", false),
      node(4, "someone", false),
      node(5, "github-actions", false, "User"),
    ],
    [1, 3],
  );
  assert.deepEqual(
    threads.map(({ id }) => id),
    [2, 3],
  );
  assert.deepEqual(
    threads[0].replies,
    [{ author: "owner", body: "글" }],
    "저장소에 쓸 수 없는 사람의 답글은 모델에 주지 않는다",
  );
});

test("모델을 부르지 않은 까닭에 생성 파일뿐인 PR 을 리뷰했다고 적지 않는다", () => {
  assert.match(skipReason("incremental", 0), /앞 결과를 이어받는다/);
  assert.match(skipReason("incremental", 1), /생성 파일뿐이라 .*이어받는다/);
  assert.match(skipReason("full", 1), /생성 파일뿐이라 리뷰하지 않았다/);
});

test("봇이 연 PR 은 자동으로 돌지 않고 workflow_dispatch 로 부른다", () => {
  assert.match(modelJob, /pull_request\.user\.type != 'Bot'/);
  assert.match(modelJob, /github\.event_name == 'workflow_dispatch' \|\|/);
});

test("비밀값을 쓰는 workflow 의 action 은 커밋 SHA 로 고정한다", () => {
  for (const [, ref] of workflow.matchAll(/uses: \S+@(\S+)/g))
    assert.match(ref, /^[0-9a-f]{40}$/);
});

test("실행 기록에서 실제로 쓴 모델 이름을 읽는다", () => {
  const init = { type: "system", subtype: "init", model: "고른 모델" };
  const result = { type: "result", modelUsage: { "답한 모델": {} } };
  assert.equal(modelsUsed(JSON.stringify([init, result])), "답한 모델");
  assert.equal(modelsUsed(JSON.stringify([init])), "고른 모델");
});

test("모델을 부르는 job 에는 쓰기 권한과 명령 실행 도구가 없다", () => {
  assert.doesNotMatch(modelJob, /: write/);
  assert.match(modelJob, /--tools Read,Grep,Glob\n/);
  assert.match(modelJob, /github_token: \$\{\{ github\.token \}\}/);
  assert.doesNotMatch(publishJob, /CLAUDE_CODE_OAUTH_TOKEN/);
});

test("PR 코드와 비밀값을 함께 쓰는 이벤트를 쓰지 않고, 도구는 기본 브랜치에서 받는다", () => {
  assert.doesNotMatch(workflow, /^ {2}pull_request_target:/m);
  assert.match(
    modelJob,
    /head\.repo\.full_name == github\.repository/,
    "포크 PR 은 자동으로 돌지 않는다",
  );
  const tools = modelJob.split("- name: 리뷰 도구를 기본 브랜치에서 받기")[1];
  assert.match(
    tools.split("- uses:")[0],
    /ref: \$\{\{ github\.event\.repository\.default_branch \}\}/,
  );
  assert.doesNotMatch(publishJob, /refs\/pull/);
  assert.doesNotMatch(workflow, /node scripts\/pr-review\/claude-review\.ts prepare/);
});

test("리뷰 작업이 실패해도 게시 job 이 돌아 claude-review 체크를 실패로 남긴다", () => {
  assert.match(publishJob, /^ {4}name: claude-review$/m);
  assert.match(
    publishJob,
    /if: \$\{\{ !cancelled\(\) && needs\.model\.result != 'skipped' \}\}/,
  );
});

test("워크플로가 받는 도구와 지시문의 기준 문서가 저장소에 있다", () => {
  const listed = [...modelJob.matchAll(/^ {12}\/(\S+)$/gm)].map(
    (match) => match[1],
  );
  assert.ok(listed.length > 0);
  for (const file of listed) assert.ok(existsSync(file), file);
  const prompt = readFileSync(
    ".github/workflows/claude-review-prompt.txt",
    "utf8",
  );
  const guide = /`\.claude-review\/tools\/([^`]+)`/.exec(prompt)?.[1] ?? "";
  assert.ok(listed.includes(guide), guide);
});

test("포크 PR 은 손으로 불러도 PR 코드를 받기 전에 멈춘다", () => {
  const check = modelJob.indexOf("- name: 포크 PR 거절");
  assert.ok(check >= 0 && check < modelJob.indexOf("- name: PR head 받기"));
});

test("PR 이 커밋해 둔 .claude-review 를 지운 뒤에 도구를 받는다", () => {
  const remove = modelJob.indexOf("run: rm -rf .claude-review\n");
  assert.ok(remove > modelJob.indexOf("- name: PR head 받기"));
  assert.ok(remove < modelJob.indexOf("- name: 리뷰 도구를 기본 브랜치에서 받기"));
});

test("PR 의 코드를 돌리는 테스트 job 에는 비밀값과 쓰기 권한이 없다", () => {
  const testJob = workflow.split(/^ {2}test:\n/m)[1].split(/^ {2}model:\n/m)[0];
  assert.doesNotMatch(testJob, /secrets\.|github\.token|: write/);
  assert.match(testJob, /persist-credentials: false/);
});
