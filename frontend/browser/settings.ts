export const WEB_PORT = Number(process.env.BROWSER_WEB_PORT ?? "3100");
export const BACKEND_PORT = Number(process.env.BROWSER_BACKEND_PORT ?? "3101");

export const WEB_BASE_URL = `http://127.0.0.1:${WEB_PORT}`;
export const BACKEND_BASE_URL = `http://127.0.0.1:${BACKEND_PORT}`;

export const AUTH_SECRET = "browser-test-auth-secret-must-be-at-least-32-characters";
export const FAMILY_UUID = "11111111-1111-4111-8111-111111111111";
/** 두 번째 가족. 가짜 백엔드는 이름만 다르고 나머지 자료는 첫 가족과 같은 값을 준다. */
export const SECOND_FAMILY_UUID = "11111111-1111-4111-8111-111111111112";
export const USER_UUID = "22222222-2222-4222-8222-222222222222";
