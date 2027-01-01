import { serverEnv } from "@/lib/env/server.env";
import { AuthResponse, RefreshTokenRequest } from "@/types";
import { serverApiPost } from "../api";
import { ServerApiError } from "../api/types";
import { saveBackendTokenCookies, type SaveBackendTokens } from "./backend-token-cookies";
import {
  SOCIAL_LOGIN_ASSERTION_HEADER,
  signSocialLoginAssertion,
} from "./social-login-assertion";

type SocialLoginRequest = {
  provider: string;
  providerId: string;
  email?: string | null;
  name?: string | null;
  image?: string | null;
};

export async function requestSocialLogin(
  data: SocialLoginRequest
): Promise<AuthResponse> {
  const socialLoginResponse = await serverApiPost<AuthResponse>(
    "/auth/social-login",
    data,
    {
      headers: {
        [SOCIAL_LOGIN_ASSERTION_HEADER]: signSocialLoginAssertion(
          data,
          serverEnv.AUTH_SECRET
        ),
      },
    }
  );

  await saveBackendTokenCookies(socialLoginResponse);

  return socialLoginResponse;
}

export async function refreshBackendToken(
  data: RefreshTokenRequest,
  saveTokens: SaveBackendTokens
): Promise<
  { success: true; data: AuthResponse } | { success: false; rejected: boolean }
> {
  try {
    const refreshTokenResponse = await serverApiPost<AuthResponse>(
      "/auth/refresh",
      data
    );

    await saveTokens(refreshTokenResponse);

    return { success: true, data: refreshTokenResponse };
  } catch (error) {
    console.error("[backend-auth.ts] refreshBackendToken error", error);
    return {
      success: false,
      rejected: error instanceof ServerApiError && error.status === 401,
    };
  }
}
