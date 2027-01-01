import { backendTokenCookies } from "@/lib/server/auth/backend-token-cookies";
import { withBackendTokenRefresh } from "@/lib/server/auth/config";
import NextAuth, { type NextAuthRequest } from "next-auth";
import { NextResponse, type NextFetchEvent, type NextRequest } from "next/server";

/**
 * Proxy 설정 (Next.js 16+)
 *
 * Next.js 16부터 middleware.ts가 proxy.ts로 변경되었습니다.
 * NextAuth의 auth 함수로 감싸 인증 미들웨어로 사용합니다.
 *
 * matcher를 사용하여 proxy가 실행될 경로를 지정합니다.
 * 정적 파일(_next/static, _next/image 등)은 제외됩니다.
 */
export async function proxy(request: NextRequest, event: NextFetchEvent) {
  let refreshedCookies: ReturnType<typeof backendTokenCookies> = [];
  const { auth } = NextAuth(withBackendTokenRefresh((tokens) => {
    refreshedCookies = backendTokenCookies(tokens);
  }));

  const handleRequest: (
    request: NextAuthRequest,
    event: NextFetchEvent,
  ) => NextResponse = (authenticatedRequest) => {
    const { pathname } = authenticatedRequest.nextUrl;
    // 초대 링크는 로그인 뒤 돌아와야 하므로 화면 요청에 주소를 남긴다.
    if (!authenticatedRequest.auth && authenticatedRequest.method === "GET" && pathname.startsWith("/invite/")) {
      const signInUrl = new URL("/auth/signin", authenticatedRequest.nextUrl);
      signInUrl.searchParams.set("callbackUrl", pathname);
      return NextResponse.redirect(signInUrl);
    }
    if (!refreshedCookies.length) return NextResponse.next();

    // 이번 요청의 조회도 새 토큰을 쓰도록 이어지는 요청에 쿠키를 넘긴다.
    for (const { name, value } of refreshedCookies) {
      authenticatedRequest.cookies.set(name, value);
    }
    const response = NextResponse.next({
      request: { headers: new Headers(authenticatedRequest.headers) },
    });
    // Auth.js가 같은 응답에 갱신한 세션 쿠키를 덧붙인다.
    for (const cookie of refreshedCookies) {
      response.cookies.set(cookie);
    }
    return response;
  };
  return auth(handleRequest)(request, event);
}

export const config = {
  matcher: [
    /*
     * Match all request paths except for the ones starting with:
     * - _next/static (static files)
     * - _next/image (image optimization files)
     * - api/auth (라우트 핸들러에서 세션을 갱신)
     * - favicon.ico (favicon file)
     * - public folder
     */
    "/((?!_next/static|_next/image|api/auth(?:/|$)|favicon.ico|.*\\.(?:svg|png|jpg|jpeg|gif|webp)$).*)",
  ],
};
