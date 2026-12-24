/**
 * 브라우저와 Next 서버 사이의 느린 망.
 *
 * 요청은 바로 넘기고 응답만 붙들었다가 늦게 준다. 서버는 이미 처리를 끝냈고 브라우저만 응답을 늦게 받는 상태다.
 * page.route 로 늦추면 Playwright 가 응답의 Set-Cookie 를 먼저 쿠키에 반영해 경쟁이 재현되지 않는다.
 */
import { createServer, request as sendRequest } from "node:http";
import { WEB_BASE_URL } from "../browser/settings.ts";
import { SLOW_WEB_PORT } from "./settings.ts";

let delayMs = 0;
let delayedCount = 0;

const server = createServer((request, response) => {
  const url = new URL(request.url ?? "/", WEB_BASE_URL);
  if (url.pathname === "/__slow") {
    if (request.method === "POST") {
      delayMs = Number(url.searchParams.get("ms"));
      delayedCount = 0;
    }
    response.writeHead(200, { "Content-Type": "application/json" });
    response.end(JSON.stringify({ delayMs, delayedCount }));
    return;
  }

  // 화면 요청(RSC, 미리 받기)만 늦춘다. 문서와 정적 파일을 늦추면 전환할 화면이 늦게 열릴 뿐이다
  const isScreenRequest = request.method === "GET" && request.headers.rsc !== undefined;
  const holdMs = isScreenRequest ? delayMs : 0;
  const upstream = sendRequest(url, { method: request.method, headers: request.headers }, (upstreamResponse) => {
    const chunks = [];
    const send = () => {
      response.writeHead(upstreamResponse.statusCode ?? 502, upstreamResponse.rawHeaders);
      response.end(Buffer.concat(chunks));
    };
    if (holdMs === 0) {
      response.writeHead(upstreamResponse.statusCode ?? 502, upstreamResponse.rawHeaders);
      upstreamResponse.pipe(response);
      return;
    }
    delayedCount += 1;
    upstreamResponse.on("data", (chunk) => chunks.push(chunk));
    upstreamResponse.on("end", () => setTimeout(send, holdMs));
  });
  upstream.on("error", () => {
    if (!response.headersSent) response.writeHead(502);
    response.end();
  });
  request.pipe(upstream);
});

server.listen(SLOW_WEB_PORT, "127.0.0.1", () => {
  console.log(`Slow web proxy listening on ${SLOW_WEB_PORT}`);
});
