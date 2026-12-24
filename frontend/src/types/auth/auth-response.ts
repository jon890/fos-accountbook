/**
 * 인증 응답 타입. 두 토큰의 수명은 백엔드 설정(JWT_EXPIRATION, JWT_REFRESH_EXPIRATION)이 정한다
 */

import type { UserInfo } from "./user-info";

export interface AuthResponse {
  accessToken: string;
  refreshToken: string;
  issuedAt: string;
  expiredAt: string;
  user: UserInfo;
}
