import { ActionError, ErrorCode } from "@/lib/errors";
import { businessError } from "@/lib/errors/action-error";
import { ServerApiError } from "@/lib/server/api/types";

/**
 * 백엔드가 권한 때문에 거절(403)했으면 이유를 알 수 있는 문구로 바꾼다.
 * `handleActionError` 는 403 을 구분하지 않아 그대로 두면 "실패했습니다" 만 보인다.
 * 버튼을 본 뒤 권한이 없어진 경우에 생긴다. 다른 에러는 그대로 돌려준다.
 */
export function toInvitationError(error: unknown): unknown {
  if (!(error instanceof ServerApiError) || error.status !== 403) {
    return error;
  }

  switch (businessError(error.errorData)?.code) {
    case "A005":
      return new ActionError(
        ErrorCode.INVALID_INPUT,
        "가족을 만든 사람만 초대 링크를 만들고 관리할 수 있습니다"
      ).addParameter("backendCode", "A005");
    case "F003":
      return new ActionError(ErrorCode.NOT_FAMILY_MEMBER);
    default:
      return error;
  }
}
