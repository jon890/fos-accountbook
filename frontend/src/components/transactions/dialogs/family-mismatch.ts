import { ErrorCode } from "@/lib/errors/error-code";
import type { ActionErrorInfo } from "@/lib/errors/action-error";
import type { WithErrorCode } from "@/actions/_form-state";
import { toast } from "sonner";

type ResultState = WithErrorCode<{ message?: string }>;

/**
 * 화면의 가족이 지금 고른 가족과 달라 저장하지 않은 실패면 알리고 창을 닫은 뒤 true 를 돌려준다.
 * 액션을 직접 부르는 창이 쓴다. 지금 가족의 화면은 액션의 응답에 실려 오므로 화면을 따로 새로 받지 않는다.
 */
export function closeIfFamilyMismatch(
  error: Pick<ActionErrorInfo, "code" | "message">,
  close: () => void,
): boolean {
  if (error.code !== ErrorCode.NOT_FAMILY_MEMBER) return false;

  toast.error(error.message);
  close();
  return true;
}

/**
 * 폼 액션을 감싸 `closeIfFamilyMismatch` 와 같은 일을 한다.
 *
 * 서버가 응답에 지금 가족의 화면을 함께 보내 이 창이 먼저 사라질 수 있다. 그래서 effect 가 아니라 응답을 받은 자리에서 알린다.
 */
export function closeOnFamilyMismatch<State extends ResultState>(
  action: (previous: State, formData: FormData) => Promise<State>,
  close: () => void,
) {
  return async (previous: State, formData: FormData): Promise<State> => {
    const next = await action(previous, formData);
    const { errorCode: code, message = "" } = next;
    if (!code || !closeIfFamilyMismatch({ code, message }, close)) return next;

    return { ...next, message: "" };
  };
}

/** 정기 등록과 고정지출의 실패를 폼 상태로 바꾼다. 가족이 다른 실패만 토스트로 알릴 문구로 싣는다 */
export function toRecurringFailure(
  error: ActionErrorInfo | undefined,
  defaultMessage: string,
) {
  const message = error?.message ?? defaultMessage;
  const isMismatch = error?.code === ErrorCode.NOT_FAMILY_MEMBER;
  const errors: Record<string, string[]> = isMismatch ? {} : { _form: [message] };
  return {
    success: false,
    errors,
    message: isMismatch ? message : "",
    errorCode: error?.code,
  };
}
