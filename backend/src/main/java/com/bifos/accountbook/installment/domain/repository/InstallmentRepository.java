package com.bifos.accountbook.installment.domain.repository;

import com.bifos.accountbook.installment.domain.entity.Installment;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.util.List;
import java.util.Optional;

public interface InstallmentRepository {

  Installment save(Installment installment);

  /** 가족의 ACTIVE 할부를 첫 결제 월 오름차순, 같으면 id 오름차순으로 준다. */
  List<Installment> findAllActiveByFamilyUuid(CustomUuid familyUuid);

  /** 가족의 할부를 지운 것까지 첫 결제 월 오름차순, 같으면 id 오름차순으로 준다. */
  List<Installment> findAllWithDeletedByFamilyUuid(CustomUuid familyUuid);

  /**
   * ACTIVE 할부 하나에 커밋까지 쓰기 잠금을 얻으며 최신 값을 읽는다.
   *
   * <p>수정은 상태까지 모든 칸을 다시 쓴다. 잠그지 않고 읽으면 겹친 삭제를 옛 ACTIVE 로 덮어써 지운 할부가 되살아난다.
   */
  Optional<Installment> lockActiveByUuidAndFamilyUuid(CustomUuid uuid, CustomUuid familyUuid);
}
