import { ActionError, type ErrorCodeType } from "@/lib/errors";

/** 폼 상태에 실패 코드를 더한다. 화면이 가족이 달라 저장하지 않은 실패(F003)를 구분할 때 쓴다 */
export type WithErrorCode<State> = State & { errorCode?: ErrorCodeType };

/** 폼 액션이 잡은 예외를 문구와 코드로 바꾼다. */
export function toFormFailure(error: unknown, defaultMessage: string) {
  return {
    success: false,
    message: error instanceof Error ? error.message : defaultMessage,
    ...(error instanceof ActionError ? { errorCode: error.code } : {}),
  };
}
