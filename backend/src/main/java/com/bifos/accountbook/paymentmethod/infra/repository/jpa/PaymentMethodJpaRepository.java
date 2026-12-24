package com.bifos.accountbook.paymentmethod.infra.repository.jpa;

import com.bifos.accountbook.paymentmethod.domain.entity.PaymentMethod;
import com.bifos.accountbook.shared.value.CustomUuid;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaymentMethodJpaRepository extends JpaRepository<PaymentMethod, Long> {

  @Query(
      """
      SELECT p
      FROM PaymentMethod p
      WHERE p.familyUuid = :familyUuid
      AND p.status = com.bifos.accountbook.paymentmethod.domain.value.PaymentMethodStatus.ACTIVE
      ORDER BY p.name ASC, p.id ASC
      """)
  List<PaymentMethod> findAllActiveByFamilyUuid(@Param("familyUuid") CustomUuid familyUuid);

  List<PaymentMethod> findAllByFamilyUuidOrderByIdAsc(CustomUuid familyUuid);

  List<PaymentMethod> findAllByFamilyUuidAndUuidIn(
      CustomUuid familyUuid, Collection<CustomUuid> uuids);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("SELECT p FROM PaymentMethod p WHERE p.familyUuid = :familyUuid ORDER BY p.id ASC")
  List<PaymentMethod> lockAllByFamilyUuid(@Param("familyUuid") CustomUuid familyUuid);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query(
      """
      SELECT p
      FROM PaymentMethod p
      WHERE p.uuid = :uuid
      AND p.familyUuid = :familyUuid
      AND p.status = com.bifos.accountbook.paymentmethod.domain.value.PaymentMethodStatus.ACTIVE
      """)
  Optional<PaymentMethod> lockActiveByUuidAndFamilyUuid(
      @Param("uuid") CustomUuid uuid, @Param("familyUuid") CustomUuid familyUuid);
}
