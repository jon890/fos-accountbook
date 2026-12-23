#!/usr/bin/env node
// PR 의 Claude 리뷰를 준비하고 게시한다. .github/workflows/claude-review.yml 이 부른다.
//
//   node claude-review.ts prepare <폴더>    볼 범위를 정하고 모델이 읽을 파일을 폴더에 쓴다. PR head 를 받은 저장소에서 돈다
//   node claude-review.ts model <실행 기록>  실제로 쓴 모델 id 를 남긴다
//   node claude-review.ts publish           모델이 낸 JSON 을 리뷰 한 건으로 게시한다. 실패하면 체크가 실패한다
//
// 모델은 읽기만 하고 게시는 이 스크립트가 한다. 모델을 부르는 job 에는 쓰기 권한이 없다.
// 의존 설치 없이 돌아 Node 내장 모듈과 gh, git 만 쓴다.
import { execFileSync, spawnSync } from "node:child_process";
import { randomUUID } from "node:crypto";
import {
  appendFileSync,
  mkdirSync,
  readFileSync,
  realpathSync,
  writeFileSync,
} from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";
import {
  git,
  readDiff,
  renderDiff,
  reviewRange,
  type Range,
  type DiffFile,
} from "./lib/review-range.ts";
import {
  RESULT_SCHEMA,
  buildReview,
  parseResult,
  readMark,
  type Mark,
  type Thread,
} from "./lib/review-report.ts";

export const MODEL = "claude-sonnet-5-6";
export const LIGHT_VERSION_LINES = 20;
// GITHUB_TOKEN 으로 단 글의 작성자다. REST 와 GraphQL 이 이름을 다르게 준다.
const BOT = "github-actions[bot]";
const BOT_GRAPHQL = "github-actions";
type Author = { login: string; __typename: string } | null;

/** GraphQL 이름에는 [bot] 이 없어 같은 이름의 사용자 계정과 섞이지 않게 종류도 본다. */
function isOurBot(author: Author): boolean {
  return author?.login === BOT_GRAPHQL && author.__typename === "Bot";
}
const PROMPT = join(
  dirname(fileURLToPath(import.meta.url)),
  "../../.github/workflows/claude-review-prompt.txt",
);

type Pull = {
  title: string;
  body: string | null;
  state: string;
  head: { sha: string; repo: { full_name: string } | null };
  base: { sha: string };
};

const IMAGE_FILE =
  /(^|\/)((docker-)?compose[^/]*\.ya?ml|Dockerfile[^/]*)$/;
const IMAGE_LINE = /^(?:\s*image:\s*|FROM\s+)([^\s#]+)(?:\s+AS\s+\S+)?\s*$/;

/** 태그와 digest 를 뗀 이미지 이름. 이미지 줄이 아니면 null 이다. */
function imageName(line: string): string | null {
  const reference = IMAGE_LINE.exec(line)?.[1];
  return reference ? reference.split("@")[0].replace(/:[^:/]*$/, "") : null;
}

/** 같은 이미지의 태그와 digest 만 올린 파일인지 본다. 이미지를 다른 것으로 바꾸면 버전 변경이 아니다. */
function onlyVersions({ path, hunks }: DiffFile): boolean {
  if (!IMAGE_FILE.test(path) || hunks.length === 0) return false;
  return hunks.every((hunk) => {
    const names = (kind: "+" | "-") =>
      hunk.filter((row) => row.kind === kind).map(({ text }) => imageName(text));
    const before = names("-");
    const after = names("+");
    return (
      !before.includes(null) && before.join("\n") === after.join("\n")
    );
  });
}

/**
 * 가볍게 볼지 정한다. 이번에 볼 변경이 문서뿐이거나 이미지 버전뿐이고 확인할 앞 지적이 없을 때다.
 * 이미지 버전 변경은 바뀐 줄이 적을 때만 가볍게 본다.
 */
export function isLight(files: DiffFile[], threads: Thread[]): boolean {
  if (threads.length > 0 || files.length === 0) return false;
  if (files.every(({ path }) => path.endsWith(".md"))) return true;
  const changed = files
    .flatMap(({ hunks }) => hunks.flat())
    .filter(({ kind }) => kind !== " ").length;
  return changed <= LIGHT_VERSION_LINES && files.every(onlyVersions);
}

/** 모델을 부르지 않은 까닭. 생성 파일뿐인 PR 을 리뷰한 것처럼 적지 않는다. */
export function skipReason(mode: Range["mode"], changed: number): string {
  const inherits = "모델을 부르지 않고 앞 결과를 이어받는다";
  if (changed === 0) return `새로 볼 변경이 없어 ${inherits}`;
  return mode === "full"
    ? "바뀐 파일이 생성 파일뿐이라 리뷰하지 않았다"
    : `새 변경이 생성 파일뿐이라 ${inherits}`;
}

/** 볼 변경이 있거나, 닫혔지만 고쳐졌는지 아직 확인하지 않은 지적이 있으면 모델을 부른다. */
export function needsModel(files: number, threads: Thread[]): boolean {
  return files > 0 || threads.some(({ resolved }) => resolved);
}

/** 우리 봇이 남긴 가장 최근 기록. 누구나 리뷰를 달 수 있어 작성자를 먼저 본다. */
export function lastMark(
  reviews: { user: { login: string } | null; body: string | null }[],
): Mark | null {
  return reviews
    .filter(({ user }) => user?.login === BOT)
    .map(({ body }) => readMark(body ?? ""))
    .reduce((last, mark) => mark ?? last, null);
}

type ThreadNode = {
  isResolved: boolean;
  path: string;
  line: number | null;
  comments: {
    nodes: {
      databaseId: number;
      url: string;
      body: string;
      author: Author;
      authorAssociation: string;
    }[];
  };
};

// 저장소에 쓸 수 있는 사람과 우리 봇의 답글만 모델에 준다.
const TRUSTED = ["OWNER", "MEMBER", "COLLABORATOR"];

/** 우리 봇이 연 스레드 가운데 아직 확인이 끝나지 않은 것. 열린 것은 언제나, 닫힌 것은 한 번 확인할 때까지 본다. */
export function openThreads(nodes: ThreadNode[], settled: number[]): Thread[] {
  return nodes.flatMap(({ isResolved, path, line, comments }) => {
    const [first, ...replies] = comments.nodes;
    if (!first || !isOurBot(first.author)) return [];
    if (isResolved && settled.includes(first.databaseId)) return [];
    return [
      {
        id: first.databaseId,
        url: first.url,
        path,
        line,
        resolved: isResolved,
        body: first.body,
        replies: replies
          .filter(
            ({ author, authorAssociation }) =>
              TRUSTED.includes(authorAssociation) || isOurBot(author),
          )
          .map(({ author, body }) => ({
            author: author?.login ?? "알 수 없음",
            body,
          })),
      },
    ];
  });
}

/** 실행 기록에서 실제로 답한 모델. 결과가 없으면 시작할 때 고른 모델이다. */
export function modelsUsed(text: string): string {
  const messages = [JSON.parse(text)].flat() as {
    type?: string;
    subtype?: string;
    model?: string;
    modelUsage?: Record<string, unknown>;
  }[];
  const used = Object.keys(
    messages.findLast(({ type }) => type === "result")?.modelUsage ?? {},
  );
  if (used.length > 0) return used.join(", ");
  return (
    messages.find(
      ({ type, subtype }) => type === "system" && subtype === "init",
    )?.model ?? "읽지 못함"
  );
}

function gh(args: string[], input?: string): string {
  return execFileSync("gh", args, {
    encoding: "utf8",
    input,
    maxBuffer: 256 * 1024 * 1024,
    stdio: ["pipe", "pipe", "inherit"],
  });
}

function pages<T>(route: string): T[] {
  return (
    JSON.parse(gh(["api", "--paginate", "--slurp", route])) as T[][]
  ).flat();
}

function loadThreads(repo: string, number: string, settled: number[]) {
  const [owner, name] = repo.split("/");
  const query = `query($owner: String!, $name: String!, $number: Int!, $endCursor: String) {
    repository(owner: $owner, name: $name) { pullRequest(number: $number) {
      reviewThreads(first: 50, after: $endCursor) {
        pageInfo { hasNextPage endCursor }
        nodes { isResolved path line comments(first: 50) { nodes { databaseId url body author { login __typename } authorAssociation } } }
      }
    } }
  }`;
  const result = JSON.parse(
    gh([
      "api",
      "graphql",
      "--paginate",
      "--slurp",
      "-f",
      `query=${query}`,
      "-f",
      `owner=${owner}`,
      "-f",
      `name=${name}`,
      "-F",
      `number=${number}`,
    ]),
  ) as {
    data: {
      repository: { pullRequest: { reviewThreads: { nodes: ThreadNode[] } } };
    };
  }[];
  return openThreads(
    result.flatMap(
      ({ data }) => data.repository.pullRequest.reviewThreads.nodes,
    ),
    settled,
  );
}

const LIGHT_PROMPT =
  "가볍게. 문서나 이미지 버전만 바꾼 변경이다. 바뀐 값과 문장이 직접 걸리는 곳만 찾아 읽고 끝낸다";
const FULL_PROMPT =
  "보통. 호출하는 쪽과 불리는 쪽, 관련 문서까지 읽는다";

function prepare(directory: string): void {
  const { repo, number } = target();
  const pull = JSON.parse(gh(["api", `repos/${repo}/pulls/${number}`])) as Pull;
  if (pull.head.repo?.full_name !== repo)
    throw new Error("포크 PR 은 리뷰하지 않는다");
  const head = git(".", ["rev-parse", "HEAD"]).trim();
  const last = lastMark(
    pages(`repos/${repo}/pulls/${number}/reviews?per_page=100`),
  );
  const again =
    process.env.REVIEW_FULL === "true" ? null : (last?.reviewed ?? null);
  // 강제 push 로 브랜치에서 빠진 커밋도 GitHub 가 갖고 있으면 받는다. 없으면 전체를 본다.
  if (again)
    spawnSync("git", ["fetch", "--quiet", "--no-tags", "origin", again]);
  const range = reviewRange(".", pull.base.sha, head, again);
  const changes = readDiff(".", range.from, head);
  const { diff, index, count } = renderDiff(changes);
  const threads = loadThreads(repo, number, last?.settled ?? []);
  const scope =
    range.mode === "full" ? "PR 전체" : `${again!.slice(0, 7)} 뒤의 변경`;

  mkdirSync(directory, { recursive: true });
  const write = (name: string, text: string) =>
    writeFileSync(join(directory, name), text);
  write("diff.txt", diff);
  write("files.txt", index);
  write("previous.json", JSON.stringify(threads, null, 2) + "\n");
  write("pr.md", `# ${pull.title}\n\n${pull.body ?? ""}\n`);
  const light = isLight(changes, threads);

  const needed = needsModel(count, threads);
  const skipped = needed ? "" : skipReason(range.mode, changes.length);
  output({
    needed: String(needed),
    skipped,
    head,
    model: MODEL,
    effort: light ? "--effort low" : "",
    scope,
    schema: JSON.stringify(RESULT_SCHEMA),
    prompt: readFileSync(PROMPT, "utf8")
      .replaceAll("{{INPUT}}", directory)
      .replaceAll("{{SCOPE}}", scope)
      .replaceAll("{{DEPTH}}", light ? LIGHT_PROMPT : FULL_PROMPT),
  });
  summary(
    needed
      ? `리뷰 범위: ${scope}, 파일 ${count}개, 확인할 앞 지적 ${threads.length}건. 부를 모델: \`${MODEL}\`${light ? ", 가볍게" : ""}`
      : `${skipped}.`,
  );
}

function recordModel(file: string | undefined): void {
  let model = "읽지 못함";
  try {
    if (file) model = modelsUsed(readFileSync(file, "utf8"));
  } catch (error) {
    console.error(error);
  }
  output({ used: model });
  summary(`실제로 쓴 모델: \`${model}\``);
}

function publish(): void {
  const { repo, number } = target();
  const env = process.env;
  if (env.REVIEW_JOB !== "success")
    throw new Error(`리뷰 작업이 성공하지 못했다(${env.REVIEW_JOB})`);
  const pull = JSON.parse(gh(["api", `repos/${repo}/pulls/${number}`])) as Pull;
  const head = env.REVIEW_HEAD ?? "";
  if (pull.head.sha !== head)
    throw new Error("리뷰하는 동안 PR 에 새 커밋이 올라왔다");
  if (env.REVIEW_NEEDED === "false") {
    summary(`${env.REVIEW_SKIPPED}.`);
    return;
  }
  git(".", ["fetch", "--quiet", "--no-tags", "origin", head]);
  const last = lastMark(
    pages(`repos/${repo}/pulls/${number}/reviews?per_page=100`),
  );
  const threads = loadThreads(repo, number, last?.settled ?? []);
  const result = parseResult(env.REVIEW_RESULT ?? "", threads);
  const ancestor = git(".", ["merge-base", pull.base.sha, head]).trim();
  const review = buildReview({
    result,
    threads,
    last,
    files: readDiff(".", ancestor, head),
    head,
    scope: env.REVIEW_SCOPE ?? "",
    model: env.REVIEW_MODEL ?? "",
  });
  const posted = JSON.parse(
    gh(
      [
        "api",
        `repos/${repo}/pulls/${number}/reviews`,
        "--method",
        "POST",
        "--input",
        "-",
      ],
      JSON.stringify({ commit_id: head, event: "COMMENT", ...review }),
    ),
  ) as { html_url: string };
  summary(`리뷰를 게시했다: ${posted.html_url}`);
  if (!result.complete)
    throw new Error("모델이 볼 범위를 끝까지 보지 못했다. 다시 돌린다");
}

function target(): { repo: string; number: string } {
  const repo = process.env.GITHUB_REPOSITORY ?? "";
  const number = process.env.PR_NUMBER ?? "";
  if (!/^[1-9]\d*$/.test(number))
    throw new Error("PR 번호는 양의 정수여야 한다");
  return { repo, number };
}

function output(values: Record<string, string>): void {
  const file = process.env.GITHUB_OUTPUT;
  for (const [name, value] of Object.entries(values)) {
    const end = randomUUID();
    if (file) appendFileSync(file, `${name}<<${end}\n${value}\n${end}\n`);
  }
}

function summary(text: string): void {
  console.log(text);
  if (process.env.GITHUB_STEP_SUMMARY)
    appendFileSync(process.env.GITHUB_STEP_SUMMARY, text + "\n\n");
}

if (
  process.argv[1] &&
  import.meta.url === pathToFileURL(realpathSync(process.argv[1])).href
) {
  const [command, argument] = process.argv.slice(2);
  try {
    if (command === "prepare" && argument) prepare(argument);
    else if (command === "model") recordModel(argument);
    else if (command === "publish") publish();
    else
      throw new Error(
        "사용법: claude-review.ts prepare <폴더> | model <실행 기록> | publish",
      );
  } catch (error) {
    const message = error instanceof Error ? error.message : String(error);
    console.log(`::error title=Claude 리뷰::${message.replaceAll("\n", " ")}`);
    summary(`실패: ${message}`);
    process.exitCode = 1;
  }
}
