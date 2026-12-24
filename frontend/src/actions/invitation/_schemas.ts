import { z } from "zod";

// 초대 토큰은 UUID 가 아니다. 백엔드가 영문 대소문자와 숫자 32자로 만든다.
// API 경로에 그대로 들어가므로 다른 문자는 거부한다.
export const InvitationTokenSchema = z.object({
  token: z.string().regex(/^[A-Za-z0-9]{32}$/),
});

export const InvitationUuidSchema = z.object({
  invitationUuid: z.string().uuid(),
});
