/**
 * 공통 응답 및 에러 타입
 */

/**
 * API 성공 응답
 */
export interface ApiSuccessResponse<T> {
  success: true;
  message?: string;
  data: T;
  timestamp: string;
}

/**
 * API 에러 응답
 */
export interface ApiErrorResponse {
  success: false;
  message: string;
  error?: ErrorDetails;
  errors?: ErrorDetails[];
  timestamp: string;
}

/**
 * 에러 상세 정보. 입력 검증 실패(400)는 필드마다 하나씩 오고 code 는 "VALIDATION_ERROR" 다.
 * 백엔드는 필드마다 message 도 보낸다. 사용자에게 보일 문장이라 action-error.ts 가 첫 문구를 그대로 쓴다.
 */
export interface ErrorDetails {
  code?: string;
  field?: string;
  rejectedValue?: unknown;
}

/**
 * 공통 페이지네이션 응답.
 * currentPage 는 백엔드 값 그대로 0부터 센다. 서비스는 요청의 page(1부터)만 바꿔 보내고 응답은 바꾸지 않는다.
 */
export interface PaginationResponse<T> {
  items: T[];
  totalElements: number;
  totalPages: number;
  currentPage: number;
}

/**
 * 카테고리 기본 정보
 */
export interface CategoryInfo {
  uuid: string;
  name: string;
  color: string;
  icon: string | null;
}

/**
 * 공통 액션 결과
 */
export interface ActionResult {
  success: boolean;
  message?: string;
}

/**
 * 사용자 가족 확인 결과
 */
export interface CheckUserFamilyResult {
  hasFamily: boolean;
  familyId?: string;
}
