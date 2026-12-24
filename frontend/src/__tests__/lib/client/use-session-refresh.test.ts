jest.mock("next-auth/react", () => ({ getSession: jest.fn(), useSession: jest.fn() }));

import { useSessionRefresh } from "@/lib/client/use-session-refresh";
import { act, renderHook } from "@testing-library/react";
import { getSession, useSession } from "next-auth/react";

const mockUseSession = useSession as jest.Mock;
const mockGetSession = getSession as jest.Mock;

function sessionWithFamily(defaultFamilyUuid: string) {
  return { user: { profile: { defaultFamilyUuid } } };
}

describe("useSessionRefresh", () => {
  const update = jest.fn();

  beforeEach(() => {
    jest.resetAllMocks();
    mockUseSession.mockReturnValue({ status: "authenticated", update });
  });

  afterEach(() => {
    jest.useRealTimers();
  });

  it("프로필을 다시 조회하도록 값을 넘겨 세션을 갱신한다", async () => {
    mockGetSession.mockResolvedValue(sessionWithFamily("family-2"));
    const { result } = renderHook(() => useSessionRefresh());

    await expect(result.current.refreshSession("family-2")).resolves.toBe(true);
    // 인자가 없으면 next-auth 는 GET 으로 세션을 읽기만 한다
    expect(update).toHaveBeenCalledTimes(1);
    expect(update).toHaveBeenCalledWith({});
  });

  it("갱신 응답은 성공해도 저장된 세션이 이전 가족이면 다시 갱신한다", async () => {
    update.mockResolvedValue(sessionWithFamily("family-2"));
    mockGetSession
      .mockResolvedValueOnce(sessionWithFamily("family-1"))
      .mockResolvedValueOnce(sessionWithFamily("family-2"));
    const { result } = renderHook(() => useSessionRefresh());

    await expect(result.current.refreshSession("family-2")).resolves.toBe(true);
    expect(update).toHaveBeenCalledTimes(2);
  });

  it("여러 번 갱신해도 이전 가족이면 실패를 돌려준다", async () => {
    mockGetSession.mockResolvedValue(sessionWithFamily("family-1"));
    const { result } = renderHook(() => useSessionRefresh());

    await expect(result.current.refreshSession("family-2")).resolves.toBe(false);
  });

  it("최초 세션을 읽는 중이면 끝날 때까지 기다렸다가 갱신한다", async () => {
    jest.useFakeTimers();
    const ignoredUpdate = jest.fn();
    mockUseSession.mockReturnValue({ status: "loading", update: ignoredUpdate });
    mockGetSession.mockResolvedValue(sessionWithFamily("family-1"));
    const { result, rerender } = renderHook(() => useSessionRefresh());

    const refreshed = result.current.refreshSession("family-1");
    mockUseSession.mockReturnValue({ status: "authenticated", update });
    rerender();
    await act(async () => {
      await jest.advanceTimersByTimeAsync(100);
    });

    await expect(refreshed).resolves.toBe(true);
    expect(ignoredUpdate).not.toHaveBeenCalled();
    expect(update).toHaveBeenCalledTimes(1);
  });
});
