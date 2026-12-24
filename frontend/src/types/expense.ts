/**
 * 지출 관련 타입
 */

import type { PaginationResponse } from "./common";

/**
 * 지출 엔티티 (클라이언트 사이드용)
 */
export interface Expense {
  userUuid: string; // 등록한 사람. 이름은 FamilyMemberSummary 에서 찾는다
  uuid: string;
  familyUuid: string;
  categoryUuid: string;
  category: {
    uuid: string;
    name: string;
    color: string;
    icon: string | null;
    excludeFromBudget?: boolean;
  } | null;
  amount: number; // 결제 금액
  refundAmount: number; // 돌려받은 금액의 합계. 환급이 없으면 0
  refundedOn: string | null; // 마지막으로 환급받은 날짜 (YYYY-MM-DD)
  netAmount: number; // 실부담액. 백엔드가 계산해 준다. 화면에서 다시 빼지 않는다
  description: string | null;
  date: string;
  excludeFromBudget: boolean; // 이 지출만 예산에서 뺀다. 카테고리가 제외면 이 값과 관계없이 빠진다
  // 이전 백엔드는 두 칸을 보내지 않는다. 삭제한 결제수단이어도 이름이 온다
  paymentMethodUuid?: string | null;
  paymentMethodName?: string | null;
  createdAt: string;
  updatedAt: string;
}

/**
 * 카테고리별 지출 통계
 */
export interface CategoryExpenseStatResponse {
  categoryUuid: string;
  categoryName: string;
  categoryIcon: string;
  categoryColor: string;
  totalAmount: number;
  count: number;
  percentage: number;
}

/**
 * 카테고리별 지출 요약 응답
 */
export interface CategoryExpenseSummaryResponse {
  totalExpense: number;
  categoryStats: CategoryExpenseStatResponse[];
}

/**
 * 지출 생성 요청
 */
export interface CreateExpenseRequest {
  categoryUuid: string;
  amount: number;
  description?: string;
  date: string; // ISO 8601 형식 (YYYY-MM-DDTHH:mm:ss)
  excludeFromBudget?: boolean;
  refundAmount?: number;
  refundedOn?: string; // YYYY-MM-DD
  paymentMethodUuid?: string;
}

/**
 * 지출 수정 요청
 */
export interface UpdateExpenseRequest {
  categoryUuid?: string;
  amount?: number;
  description?: string;
  date?: string;
  excludeFromBudget?: boolean; // false 도 바꾸는 값이다. 보내지 않으면 기존 값이 남는다
  refundAmount?: number; // 0 이면 환급을 지운다. 보내지 않으면 기존 환급이 남는다
  refundedOn?: string; // YYYY-MM-DD
  paymentMethodUuid?: string; // 보내지 않으면 기존 결제수단이 남는다
  clearPaymentMethod?: true; // 결제수단을 비운다. paymentMethodUuid 와 함께 보내면 백엔드가 거절한다
}

/**
 * 지출 목록 조회 파라미터
 */
export interface GetExpensesParams {
  familyUuid: string;
  categoryId?: string;
  paymentMethodId?: string;
  startDate?: string;
  endDate?: string;
  page?: number;
  limit?: number;
}

/**
 * 지출 목록 조회 응답
 */
export type GetExpensesResponse = PaginationResponse<Expense>;

/**
 * 지출 생성 폼 상태
 */
export type CreateExpenseFormState = {
  errors?: {
    amount?: string[];
    description?: string[];
    categoryId?: string[];
    date?: string[];
    refundAmount?: string[];
    refundedOn?: string[];
    paymentMethodUuid?: string[];
  };
  message?: string;
  success?: boolean;
};

/**
 * 지출 수정 폼 상태
 */
export type UpdateExpenseFormState = {
  errors?: {
    amount?: string[];
    description?: string[];
    categoryId?: string[];
    date?: string[];
    refundAmount?: string[];
    refundedOn?: string[];
    paymentMethodUuid?: string[];
  };
  message?: string;
  success?: boolean;
};

/**
 * ExpenseItem 컴포넌트용 타입
 * UI에서 사용하기 편리하도록 확장
 */
export interface ExpenseItemData
  extends Pick<Expense, "uuid" | "categoryUuid"> {
  amount: string | number; // 문자열(백엔드 응답) 또는 숫자(클라이언트 변환) 모두 허용
  description?: string | null | undefined; // UI에서 null, undefined 모두 허용
  date: string; // ISO 8601 형식 문자열
  categoryName: string;
  categoryColor: string | undefined;
  categoryIcon: string;
}
