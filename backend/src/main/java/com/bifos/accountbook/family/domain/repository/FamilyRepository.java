package com.bifos.accountbook.family.domain.repository;

import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.repository.projection.FamilyWithCountsProjection;
import com.bifos.accountbook.family.domain.value.ExpenseHistoryCutoff;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/** 가족 Repository 인터페이스 JPA에 의존하지 않는 순수 도메인 레이어 인터페이스 */
public interface FamilyRepository {

  /** 가족 저장 */
  Family save(Family family);

  /** UUID로 가족 조회 */
  Optional<Family> findByUuid(CustomUuid uuid);

  /** UUID로 활성화된 가족 조회 (삭제되지 않은) */
  Optional<Family> findActiveByUuid(CustomUuid uuid);

  /** 활성 가족 행에 쓰기 잠금을 얻는다. 쓰기 트랜잭션에서 호출한다. */
  Optional<Family> lockActiveByUuid(CustomUuid uuid);

  /**
   * 활성 가족 행에 쓰기 잠금을 얻고 지출 이력 시각 상한을 DB 에서 바로 읽는다 (ADR-B31). 영속성 컨텍스트의 가족 엔티티를 거치지 않아 낡은 값을 읽지 않는다.
   * 가족이 없으면 비어 있다.
   */
  Optional<ExpenseHistoryCutoff> lockExpenseHistoryCutoff(CustomUuid familyUuid);

  /** 지출 이력 시각 상한을 지금 값과 {@code at} 가운데 큰 값으로 올린다. 가족의 수정 시각은 바꾸지 않는다. */
  void advanceExpenseHistoryCutoff(CustomUuid familyUuid, LocalDateTime at);

  /** 모든 활성 가족 조회 */
  List<Family> findAllActive();

  /** 사용자가 속한 가족 목록을 멤버/지출/카테고리 카운트와 함께 단일 쿼리로 조회 (N+1 방지) */
  List<FamilyWithCountsProjection> findFamiliesWithCountsByUserUuid(CustomUuid userUuid);
}
