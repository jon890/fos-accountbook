import { defineConfig, devices } from "@playwright/test";
import { resolve } from "node:path";
import { AUTH_SECRET, BACKEND_BASE_URL, WEB_BASE_URL } from "../browser/settings";
import { FAMILY_BACKEND_BASE_URL, SLOW_WEB_BASE_URL } from "./settings";

const browserDir = resolve(__dirname, "../browser");

/**
 * 느린 망에서만 나는 결함을 재현하는 테스트.
 * 실행: `pnpm exec playwright test --config e2e/playwright.config.ts`
 *
 * 파일 이름은 *.e2e.ts 다. *.spec.ts 로 두면 Jest 가 함께 집는다.
 */
export default defineConfig({
  testDir: ".",
  testMatch: "*.e2e.ts",
  workers: 1,
  fullyParallel: false,
  outputDir: resolve(__dirname, "../test-results"),
  use: { baseURL: SLOW_WEB_BASE_URL, trace: "retain-on-failure" },
  projects: [
    {
      name: "mobile",
      use: { ...devices["Desktop Chrome"], viewport: { width: 390, height: 844 } },
    },
    {
      name: "desktop",
      use: { ...devices["Desktop Chrome"], viewport: { width: 1280, height: 900 } },
    },
  ],
  webServer: [
    {
      command: "node fake-backend.mjs",
      cwd: browserDir,
      url: `${BACKEND_BASE_URL}/__test/unhandled`,
      reuseExistingServer: false,
    },
    {
      command: "node family-backend.mjs",
      url: `${FAMILY_BACKEND_BASE_URL}/__test/writes`,
      reuseExistingServer: false,
    },
    {
      command: "node slow-web-proxy.mjs",
      url: `${SLOW_WEB_BASE_URL}/__slow`,
      reuseExistingServer: false,
    },
    {
      command: "node web-server.mjs",
      cwd: browserDir,
      url: WEB_BASE_URL,
      reuseExistingServer: false,
      timeout: 180_000,
      env: {
        AUTH_URL: SLOW_WEB_BASE_URL,
        AUTH_SECRET,
        AUTH_GOOGLE_ID: "browser-google-id",
        AUTH_GOOGLE_SECRET: "browser-google-secret",
        AUTH_NAVER_ID: "browser-naver-id",
        AUTH_NAVER_SECRET: "browser-naver-secret",
        AUTH_TRUST_HOST: "true",
        BACKEND_API_URL: `${FAMILY_BACKEND_BASE_URL}/api/v1`,
      },
    },
  ],
});
