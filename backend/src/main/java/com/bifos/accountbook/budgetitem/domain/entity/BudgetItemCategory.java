package com.bifos.accountbook.budgetitem.domain.entity;

import com.bifos.accountbook.shared.value.CustomUuid;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 예산 항목이 세는 지출 카테고리. status 가 없고, 묶음에서 빠지거나 항목이나 카테고리를 지우면 행을 실제로 지운다 (ADR-B25).
 *
 * <p>그래서 행이 있는 카테고리는 항상 활성 항목에 속한다. 생활비 합계 쿼리는 항목의 status 를 보지 않고 이 테이블만 본다.
 */
@Entity
@Table(
    name = "budget_item_categories",
    indexes = {@Index(name = "idx_budget_item_categories_item", columnList = "budget_item_uuid")})
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BudgetItemCategory {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "budget_item_uuid", nullable = false, length = 36)
  private CustomUuid budgetItemUuid;

  /** 카테고리 하나는 항목 하나에만 속한다. 유일 키가 동시 요청도 막는다. */
  @Column(name = "category_uuid", nullable = false, unique = true, length = 36)
  private CustomUuid categoryUuid;
}
