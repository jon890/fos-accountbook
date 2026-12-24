package com.bifos.accountbook.installment.application.service;

import com.bifos.accountbook.installment.application.dto.InstallmentRecord;
import com.bifos.accountbook.installment.domain.entity.Installment;
import com.bifos.accountbook.installment.domain.repository.InstallmentRepository;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 카드 거래 가져오기가 대조할 할부를 주고 새 할부를 저장한다. 권한은 부르는 쪽이 먼저 확인한다. */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class InstallmentReconciliationService {

  private final InstallmentRepository installmentRepository;

  /** 가족의 모든 할부. 지운 할부도 준다. */
  public List<InstallmentRecord> findRecords(CustomUuid familyUuid) {
    return installmentRepository.findAllWithDeletedByFamilyUuid(familyUuid).stream()
        .map(InstallmentRecord::from)
        .toList();
  }

  public CustomUuid create(
      CustomUuid familyUuid,
      CustomUuid userUuid,
      String name,
      BigDecimal totalAmount,
      int installmentMonths,
      YearMonth startMonth) {
    return installmentRepository
        .save(
            Installment.builder()
                .familyUuid(familyUuid)
                .userUuid(userUuid)
                .name(name)
                .totalAmount(totalAmount)
                .installmentMonths(installmentMonths)
                .startMonth(startMonth.toString())
                .build())
        .getUuid();
  }
}
