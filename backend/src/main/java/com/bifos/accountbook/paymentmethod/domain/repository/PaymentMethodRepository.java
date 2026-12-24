package com.bifos.accountbook.paymentmethod.domain.repository;

import com.bifos.accountbook.paymentmethod.domain.entity.PaymentMethod;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PaymentMethodRepository {

  PaymentMethod save(PaymentMethod paymentMethod);

  /** 가족의 ACTIVE 결제수단을 이름순, 같으면 id 순으로 준다. */
  List<PaymentMethod> findAllActiveByFamilyUuid(CustomUuid familyUuid);

  /** 가족의 결제수단을 지운 것까지 id 순으로 준다. */
  List<PaymentMethod> findAllWithDeletedByFamilyUuid(CustomUuid familyUuid);

  /** 가족의 결제수단 가운데 주어진 UUID 의 것을 지운 것까지 준다. */
  List<PaymentMethod> findAllByFamilyUuidAndUuidIn(
      CustomUuid familyUuid, Collection<CustomUuid> uuids);

  /** 가족의 결제수단(지운 것 포함)에 쓰기 잠금을 얻으며 최신 값을 읽는다. 가족 행을 먼저 잠근 트랜잭션에서 부른다. */
  List<PaymentMethod> lockAllByFamilyUuid(CustomUuid familyUuid);

  /** ACTIVE 결제수단 하나에 쓰기 잠금을 얻으며 최신 값을 읽는다. 가족 행을 먼저 잠근 트랜잭션에서 부른다. */
  Optional<PaymentMethod> lockActiveByUuidAndFamilyUuid(CustomUuid uuid, CustomUuid familyUuid);
}
