import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { z } from "zod";
import { expect, test } from "./fixtures";
import { BACKEND_BASE_URL, FAMILY_UUID } from "./settings";

const uuid = z.uuid();

test("가짜 백엔드에 적은 UUID를 Server Action에서 사용할 수 있다", () => {
  for (const file of ["fake-backend.mjs", "settings.ts"]) {
    const source = readFileSync(resolve(__dirname, file), "utf8");
    const uuidFields = source.matchAll(/\b\w*uuid\s*(?::|=)\s*["']([^"']*)["']/gi);
    const uuidLiterals = source.matchAll(/["'](\w{8}-\w{4}-\w{4}-\w{4}-\w{12})["']/g);
    const values = new Set([...uuidFields, ...uuidLiterals].map(([, value]) => value));
    const invalidUuids = [...values].filter(
      (value) => !uuid.safeParse(value).success,
    );

    expect(invalidUuids, file).toEqual([]);
  }
});

test("가짜 백엔드가 추가로 만든 알림에도 유효한 UUID가 있다", async ({ request }) => {
  const setup = await request.post(`${BACKEND_BASE_URL}/__test/notifications-count`, {
    data: { extra: 1 },
  });
  expect(setup.ok()).toBe(true);

  const response = await request.get(
    `${BACKEND_BASE_URL}/api/v1/families/${FAMILY_UUID}/notifications`,
  );
  expect(response.ok()).toBe(true);
  const { data } = await response.json();
  expect(data.notifications).toContainEqual(
    expect.objectContaining({ title: "추가 알림 1", notificationUuid: expect.any(String) }),
  );
  expect(z.array(z.object({ notificationUuid: uuid })).safeParse(data.notifications).success).toBe(
    true,
  );
});
