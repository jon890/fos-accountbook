import { auth } from "@/lib/server/auth";
import { NextResponse } from "next/server";

/**
 * Proxy 설정 (Next.js 16+)
 *
 * Next.js 16부터 middleware.ts가 proxy.ts로 변경되었습니다.
 * NextAuth의 auth 함수로 감싸 인증 미들웨어로 사용합니다.
 *
 * matcher를 사용하여 proxy가 실행될 경로를 지정합니다.
 * 정적 파일(_next/static, _next/image 등)은 제외됩니다.
 */
export const proxy = auth((request) => {
  const { pathname } = request.nextUrl;

  // 인증 레이아웃은 요청 경로를 몰라 첫 화면으로만 보낸다. 초대 링크는 로그인 뒤 돌아와야 하므로 여기서 주소를 남긴다.
  // server action(POST)은 액션이 로그인이 필요하다고 알리므로 화면 요청만 보낸다.
  if (!request.auth && request.method === "GET" && pathname.startsWith("/invite/")) {
    const signInUrl = new URL("/auth/signin", request.nextUrl);
    signInUrl.searchParams.set("callbackUrl", pathname);
    return NextResponse.redirect(signInUrl);
  }
});

export const config = {
  matcher: [
    /*
     * Match all request paths except for the ones starting with:
     * - _next/static (static files)
     * - _next/image (image optimization files)
     * - favicon.ico (favicon file)
     * - public folder
     */
    "/((?!_next/static|_next/image|favicon.ico|.*\\.(?:svg|png|jpg|jpeg|gif|webp)$).*)",
  ],
};
