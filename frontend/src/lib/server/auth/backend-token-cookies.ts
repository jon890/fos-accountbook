import { serverEnv } from "@/lib/env/server.env";
import type { AuthResponse } from "@/types";
import { cookies } from "next/headers";

type BackendTokens = Pick<AuthResponse, "accessToken" | "refreshToken">;
export type SaveBackendTokens = (tokens: BackendTokens) => void | Promise<void>;

export function backendTokenCookies({ accessToken, refreshToken }: BackendTokens) {
  const options = {
    httpOnly: true,
    secure: serverEnv.NODE_ENV === "production",
    sameSite: "lax" as const,
    path: "/",
  };
  return [
    { ...options, name: "backend_access_token", value: accessToken, maxAge: 24 * 60 * 60 },
    { ...options, name: "backend_refresh_token", value: refreshToken, maxAge: 30 * 24 * 60 * 60 },
  ];
}

export const saveBackendTokenCookies: SaveBackendTokens = async (tokens) => {
  const store = await cookies();
  for (const cookie of backendTokenCookies(tokens)) {
    store.set(cookie);
  }
};
