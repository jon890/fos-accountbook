/**
 * 선택 칸을 폼에서 떼어 내려고 `form` 에 넘기는, 없는 폼의 id.
 *
 * 저장이 실패해도 React 는 폼을 초기화하고, 폼에 속한 Radix 선택 칸과 라디오 그룹은 그때 창을 연 때의 값으로 되돌아간다.
 * 값은 숨은 입력이 보내므로 폼에 속하지 않아도 된다. 폼 액션을 쓰는 창의 Radix 선택 칸과 라디오 그룹에는 모두 넘긴다.
 */
export const DETACHED_FORM = "detached-from-form";
