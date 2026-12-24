package com.bifos.accountbook.notification.domain.value;

import com.bifos.accountbook.shared.value.CodeEnum;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 알림 타입 */
@Getter
@RequiredArgsConstructor
public enum NotificationType implements CodeEnum {
  /** 예산 50% 초과 경고 */
  BUDGET_50_EXCEEDED("BUDGET_50_EXCEEDED", "예산 50% 초과", "이번 달 예산의 50%를 초과했습니다."),

  /** 예산 80% 초과 경고 */
  BUDGET_80_EXCEEDED("BUDGET_80_EXCEEDED", "예산 80% 초과", "이번 달 예산의 80%를 초과했습니다."),

  /** 예산 100% 초과 (예산 초과) */
  BUDGET_100_EXCEEDED("BUDGET_100_EXCEEDED", "예산 100% 초과", "이번 달 예산을 초과했습니다."),

  RECURRING_EXPENSE_CREATED("RECURRING_EXPENSE_CREATED", "반복 지출 자동 생성", "반복 지출이 자동으로 생성되었습니다."),

  /** 고정비 납부 예정. 구성원·보낸 날마다 한 행이며 항목 이름과 예정일을 담고 금액은 담지 않는다. */
  RECURRING_EXPENSE_DUE("RECURRING_EXPENSE_DUE", "고정비 납부 예정", "곧 낼 고정비가 있어요."),

  /** 반복 수입 자동 기록. 구성원·실제 처리일마다 한 행이며 건수만 담는다. */
  RECURRING_INCOME_CREATED("RECURRING_INCOME_CREATED", "반복 수입 자동 기록", "반복 수입이 자동으로 기록되었습니다.");

  private final String code;
  private final String displayName;
  private final String defaultMessage;
}
