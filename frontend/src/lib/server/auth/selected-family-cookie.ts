import { serverEnv } from "@/lib/env/server.env";
import { cookies } from "next/headers";
import { z } from "zod";

const COOKIE_NAME = "selected_family_uuid";
/** 브라우저가 허용하는 최대 기간. 요청마다 다시 쓰지 않으므로 길게 둔다 */
const MAX_AGE_SECONDS = 400 * 24 * 60 * 60;

/**
 * 이 브라우저에서 고른 가족.
 *
 * 세션 쿠키는 모든 요청의 응답이 다시 쓴다. 선택한 가족을 세션에만 두면 전환 전에 떠난 요청의 응답이 늦게 왔을 때 이전 가족으로 돌아간다.
 * 그래서 사용자가 가족을 고른 응답만 쓰는 쿠키에 따로 둔다. 화면 요청이나 토큰 갱신에서 이 쿠키를 쓰지 않는다.
 *
 * 사용자가 고칠 수 있는 값이다. 여기서는 API 경로에 넣어도 되는 형식인지만 보고, 구성원인지는 백엔드가 요청마다 확인한다.
 */
export async function readSelectedFamily(): Promise<string | null> {
  const value = (await cookies()).get(COOKIE_NAME)?.value;
  const parsed = z.string().uuid().safeParse(value);
  return parsed.success ? parsed.data : null;
}

export async function saveSelectedFamily(familyUuid: string): Promise<void> {
  (await cookies()).set(COOKIE_NAME, familyUuid, {
    httpOnly: true,
    secure: serverEnv.NODE_ENV === "production",
    sameSite: "lax",
    maxAge: MAX_AGE_SECONDS,
    path: "/",
  });
}

/** 로그인할 때 이전 사용자의 선택을 지운다. */
export async function clearSelectedFamily(): Promise<void> {
  (await cookies()).delete(COOKIE_NAME);
}
