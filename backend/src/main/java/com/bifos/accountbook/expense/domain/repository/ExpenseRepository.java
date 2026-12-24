package com.bifos.accountbook.expense.domain.repository;

import com.bifos.accountbook.expense.domain.entity.Expense;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** 지출 Repository 인터페이스 JPA에 의존하지 않는 순수 도메인 레이어 인터페이스 */
public interface ExpenseRepository {

  /** 지출 저장 */
  Expense save(Expense expense);

  /** UUID로 지출 조회 */
  Optional<Expense> findByUuid(CustomUuid uuid);

  /** UUID로 활성화된 지출 조회 (삭제되지 않은) */
  Optional<Expense> findActiveByUuid(CustomUuid uuid);

  /** UUID로 활성 지출에 쓰기 잠금을 얻으며 조회한다. 가족 행을 먼저 잠근 쓰기 트랜잭션에서 부른다 (ADR-B31). */
  Optional<Expense> lockActiveByUuid(CustomUuid uuid);

  /** 카테고리의 모든 지출(지운 것 포함)에 UUID 순으로 쓰기 잠금을 얻으며 조회한다. */
  List<Expense> lockAllByCategoryUuid(CustomUuid categoryUuid);

  /** 가족 UUID로 모든 활성 지출 조회 (페이징) */
  Page<Expense> findAllByFamilyUuid(CustomUuid familyUuid, Pageable pageable);

  /** 가족 UUID와 날짜 범위로 지출 조회 */
  List<Expense> findByFamilyUuidAndDateBetween(
      CustomUuid familyUuid, LocalDateTime startDate, LocalDateTime endDate);

  /** 기간(시작 이상, 끝 미만)의 지출을 지운 것까지 날짜순, 같으면 id 순으로 준다. */
  List<Expense> findAllWithDeletedByFamilyUuidAndDate(
      CustomUuid familyUuid, LocalDateTime startDate, LocalDateTime endDateExclusive);

  /** 가족의 지출 가운데 주어진 UUID 의 것을 지운 것까지 날짜순, 같으면 id 순으로 준다. */
  List<Expense> findAllWithDeletedByFamilyUuidAndUuidIn(
      CustomUuid familyUuid, Collection<CustomUuid> uuids);

  /** 가족 UUID와 필터링 조건으로 지출 조회 (페이징). 기간은 startDate 이상, endDateExclusive 미만이다. */
  Page<Expense> findByFamilyUuidWithFilters(
      CustomUuid familyUuid,
      CustomUuid categoryUuid,
      CustomUuid paymentMethodUuid,
      LocalDateTime startDate,
      LocalDateTime endDateExclusive,
      Pageable pageable);

  /** 가족 UUID로 지출 개수 조회 (삭제되지 않은) */
  int countByFamilyUuid(CustomUuid familyUuid);

  /** 가족 UUID와 날짜 범위로 지출 금액 합계 조회 예산 알림 체크용. 끝 시각은 포함하지 않는다. */
  BigDecimal sumAmountByFamilyUuidAndDateBetween(
      CustomUuid familyUuid, LocalDateTime startDate, LocalDateTime endDateExclusive);

  /**
   * 특정 카테고리의 모든 지출을 다른 카테고리로 이동 카테고리 삭제 시 호출됨
   *
   * @param oldCategoryUuid 이동 전 카테고리 UUID
   * @param newCategoryUuid 이동 후 카테고리 UUID
   * @param updatedAt 옮긴 지출의 수정 시각
   */
  void moveExpenses(
      CustomUuid oldCategoryUuid, CustomUuid newCategoryUuid, LocalDateTime updatedAt);

  /** 가족의 모든 활성 지출을 DELETED 상태로 벌크 변경 */
  long softDeleteAllByFamilyUuid(CustomUuid familyUuid);
}
