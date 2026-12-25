/**
 * 이미지와 manifest 처럼 oklch 를 쓸 수 없는 곳에 넣는 브랜드 색이다.
 * globals.css 의 --color-brand-500 을 sRGB 로 바꾼 값이고, 그 토큰을 바꾸면 함께 바꾼다.
 * 미리보기 이미지를 그리는 satori 가 oklch 를 읽지 못해 ADR-F13 의 예외로 hex 를 쓴다.
 */
export const BRAND_COLOR_HEX = "#3289fc";
