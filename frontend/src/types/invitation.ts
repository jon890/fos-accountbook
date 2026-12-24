/**
 * 초대 관련 타입
 */

/**
 * 초대장 응답 (백엔드 API)
 */
export interface InvitationResponse {
  uuid: string;
  familyUuid: string;
  familyName: string | null;
  token: string;
  // 만료와 사용 여부는 응답에 따로 없다. 서비스가 status 와 expiresAt 으로 계산한다
  status: string; // "PENDING" | "ACCEPTED" | "EXPIRED" | "CANCELLED"
  expiresAt: string;
  createdAt: string;
  // inviter 와 memberCount 는 로그인 전에도 여는 토큰 조회에서만 온다. 그래서 이름과 사진만 싣는다
  inviter: { name: string | null; avatarUrl: string | null } | null;
  memberCount: number | null;
}

/**
 * 초대장 생성 요청
 */
export interface CreateInvitationRequest {
  // 백엔드가 읽는 이름은 expirationHours 라 이 값은 쓰이지 않는다. 만료는 백엔드 기본값인 72시간이다
  expiresInHours?: number;
}

/**
 * 초대 수락 요청
 */
export interface AcceptInvitationRequest {
  token: string;
}

/**
 * 초대 정보 (클라이언트 사이드)
 */
export interface InvitationInfo {
  uuid: string;
  token: string;
  expiresAt: Date;
  createdAt: Date;
  isExpired: boolean;
  isUsed: boolean;
  inviteUrl: string;
}

/**
 * 초대 생성 결과
 */
export interface CreateInvitationResult {
  success: boolean;
  invitation?: InvitationInfo;
  message: string;
}

/**
 * 초대 액션 결과
 */
export interface InvitationActionResult {
  success: boolean;
  message: string;
  familyUuid?: string;
}

/**
 * 초대 정보 조회 결과
 */
export interface InvitationInfoResult {
  valid: boolean;
  familyName?: string;
  expiresAt?: Date;
  message?: string;
}
