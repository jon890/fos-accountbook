/**
 * 할부 관련 타입. 계산 필드는 백엔드가 서울 기준 이번 달로 채운다.
 * 계산 규칙은 backend 의 installment 도메인 InstallmentSchedule 이 정한다.
 */

import { installmentInputSchema } from "@/lib/schemas/installment";
import z from "zod";

export type InstallmentProgress = "UPCOMING" | "IN_PROGRESS" | "COMPLETED";

export interface Installment {
  uuid: string;
  userUuid: string; // 등록한 사람
  name: string;
  totalAmount: number;
  installmentMonths: number; // 2~60
  startMonth: string; // YYYY-MM
  endMonth: string; // YYYY-MM
  memo: string | null;
  monthlyAmount: number;
  firstMonthAmount: number;
  currentRound: number; // 0 ~ installmentMonths
  thisMonthAmount: number;
  remainingAmount: number;
  progress: InstallmentProgress;
  createdAt: string;
  updatedAt: string;
}

/** 생성과 수정의 입력 */
export type InstallmentInput = z.infer<typeof installmentInputSchema>;
