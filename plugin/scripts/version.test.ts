import { expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import { join } from "node:path";

const read = (path: string) => readFileSync(join(import.meta.dir, "..", path), "utf8");

test("plugin.json, package.json, CHANGELOG 첫 항목의 버전이 서로 같다", () => {
  const plugin = JSON.parse(read(".claude-plugin/plugin.json")).version;
  const packaged = JSON.parse(read("package.json")).version;
  const changelog = read("CHANGELOG.md").match(/^## (\S+)/m)?.[1];
  expect(packaged).toBe(plugin);
  expect(changelog).toBe(plugin);
});
