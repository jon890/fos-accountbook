/**
 * 문서를 새로 불러 이동한다.
 * 라우터로 옮기면 브라우저가 옛 세션으로 미리 받은 화면을 다시 쓸 수 있다.
 * 그 화면을 서버에서 비우지 못했을 때만 쓴다.
 */
export function loadDocument(href: string) {
  window.location.assign(href);
}
