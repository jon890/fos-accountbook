/** 브라우저가 여는 주소. 응답을 늦추는 프록시를 거쳐 Next 서버(WEB_BASE_URL)로 간다. */
export const SLOW_WEB_PORT = Number(process.env.E2E_SLOW_WEB_PORT ?? "3102");
export const SLOW_WEB_BASE_URL = `http://127.0.0.1:${SLOW_WEB_PORT}`;

/** Next 서버가 부르는 백엔드. 가족마다 다른 자료를 주고 쓰기를 기록한 뒤 가짜 백엔드(BACKEND_BASE_URL)로 넘긴다. */
export const FAMILY_BACKEND_PORT = Number(process.env.E2E_FAMILY_BACKEND_PORT ?? "3103");
export const FAMILY_BACKEND_BASE_URL = `http://127.0.0.1:${FAMILY_BACKEND_PORT}`;

/** 가족마다 다른 초대 링크의 토큰. 백엔드처럼 영문 대소문자와 숫자 32자다. */
export const FAMILY_INVITATION_TOKEN = "FirstFamilyInviteToken0123456789";
export const SECOND_FAMILY_INVITATION_TOKEN = "SecondFamilyInviteToken012345678";
