import { expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { Client } from "@modelcontextprotocol/sdk/client/index.js";
import { StdioClientTransport } from "@modelcontextprotocol/sdk/client/stdio.js";

const root = join(import.meta.dir, "..");
const read = (path: string) => readFileSync(join(root, path), "utf8");
const jsonVersion = (path: string): string => JSON.parse(read(path)).version;

test("plugin.json, connector.json, CHANGELOG 첫 항목의 버전이 package.json 과 같다", () => {
  const expected = jsonVersion("package.json");
  expect(jsonVersion(".claude-plugin/plugin.json")).toBe(expected);
  expect(jsonVersion("connector.json")).toBe(expected);
  expect(read("CHANGELOG.md").match(/^## (\S+)/m)?.[1]).toBe(expected);
});

test("배포 번들의 MCP 서버가 알리는 버전이 package.json 과 같다", async () => {
  const client = new Client({ name: "version-test", version: "1.0.0" });
  await client.connect(
    new StdioClientTransport({
      command: process.execPath,
      args: [join(root, "dist/accountbook-mcp.js")],
      stderr: "pipe",
    }),
  );
  try {
    expect(client.getServerVersion()?.version).toBe(jsonVersion("package.json"));
  } finally {
    await client.close();
  }
});
