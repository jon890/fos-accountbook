jest.mock("@/lib/server/api/client", () => ({
  serverApiDelete: jest.fn(),
  serverApiGet: jest.fn(),
  serverApiPost: jest.fn(),
  serverApiPut: jest.fn(),
}));

import { createIncome } from "@/services/income/income-service";
import { serverApiPost } from "@/lib/server/api/client";

const mockServerApiPost = jest.mocked(serverApiPost);

describe("income-service", () => {
  beforeEach(() => {
    jest.clearAllMocks();
    mockServerApiPost.mockResolvedValue(undefined);
  });

  it("한국 시간 새벽에 날짜 없이 등록하면 전날로 저장될 UTC 시각을 보내지 않는다", async () => {
    // 한국 시간 2026-10-01 05:00. 백엔드는 날짜가 없으면 한국 시간의 지금을 쓴다
    jest.useFakeTimers({ now: new Date("2026-09-30T20:00:00Z") });
    try {
      await createIncome("family-1", { amount: 1000, categoryId: "category-1" });
    } finally {
      jest.useRealTimers();
    }
    expect(mockServerApiPost.mock.calls[0][1]).not.toHaveProperty("date");
  });

  it("고른 날짜는 그 날짜 그대로 보낸다", async () => {
    await createIncome("family-1", { amount: 1000, categoryId: "category-1", date: "2026-10-01" });
    expect(mockServerApiPost.mock.calls[0][1]).toHaveProperty("date", "2026-10-01T00:00:00.000Z");
  });
});
