/**
 * 대시보드 관련 타입
 */

/**
 * 한 달 통계. 분석 화면 위쪽 카드와 예산 화면이 쓴다.
 * monthlyExpense 는 고정지출을 뺀 예산 합계이고 예산 항목의 지출은 포함한다 (backend/docs/features/budget/design.md).
 * 그 달 모든 지출의 합계가 아니다.
 */
export interface DashboardStats {
  monthlyExpense: number;
  monthlyIncome: number;
  remainingBudget: number;
  familyMembers: number;
  budget: number;
  year: number;
  month: number;
}

/**
 * 최근 지출 내역. getRecentExpenses 의 반환 타입이며 지금은 쓰는 화면이 없다
 */
export interface RecentExpense {
  id: string;
  uuid: string;
  amount: string;
  description: string | null;
  date: string; // ISO 8601 형식 문자열
  category: {
    uuid: string;
    name: string;
    color: string | undefined;
    icon: string;
  };
  createdBy?: {
    uuid: string;
    name: string;
  };
}

/**
 * 카테고리별 지출 분포 항목
 */
export interface CategoryBreakdownItem {
  categoryUuid: string;
  name: string;
  icon: string;
  color?: string;
  totalAmount: number;
  percentage: number;
}

/**
 * 월별 카테고리 지출 분포
 */
export interface MonthlyCategoryBreakdown {
  year: number;
  month: number;
  totalExpense: number;
  items: CategoryBreakdownItem[];
}

export interface MemberAmount {
  userUuid: string;
  amount: number;
}

/** 달력 홈이 쓰는 날짜별 합계. 분석과 예산 화면에는 memberExpenses 를 뺀 값을 넘긴다 */
export interface DailyStatsWithMembers {
  year: number;
  month: number;
  dailyStats: Array<{
    date: string;
    income: number;
    expense: number;
    memberExpenses: MemberAmount[];
  }>;
  totalIncome: number;
  totalExpense: number;
}
