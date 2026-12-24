package com.bifos.accountbook.expense.application.service;

import com.bifos.accountbook.expense.application.dto.ExpenseRecord;
import com.bifos.accountbook.expense.application.event.ExpenseCreatedEvent;
import com.bifos.accountbook.expense.domain.entity.Expense;
import com.bifos.accountbook.expense.domain.repository.ExpenseRepository;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 카드 거래 가져오기가 대조할 지출을 주고 새 지출을 저장한다. 권한은 부르는 쪽이 먼저 확인한다. */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class ExpenseReconciliationService {

  private final ExpenseRepository expenseRepository;
  private final ApplicationEventPublisher eventPublisher;

  /** 날짜가 기간 안(양 끝 포함)이거나 UUID 가 주어진 지출. 지운 지출도 준다. */
  public List<ExpenseRecord> findRecords(
      CustomUuid familyUuid, LocalDate from, LocalDate to, Collection<CustomUuid> uuids) {
    return Stream.concat(
            expenseRepository
                .findAllWithDeletedByFamilyUuidAndDate(
                    familyUuid, from.atStartOfDay(), to.plusDays(1).atStartOfDay())
                .stream(),
            expenseRepository.findAllWithDeletedByFamilyUuidAndUuidIn(familyUuid, uuids).stream())
        .map(ExpenseRecord::from)
        .distinct()
        .toList();
  }

  /** 새 지출을 저장하고 등록 이벤트를 낸다. 가족을 잠그고 카테고리와 결제수단을 확인한 트랜잭션에서 부른다. */
  public CustomUuid create(
      Family family,
      CustomUuid userUuid,
      CustomUuid categoryUuid,
      CustomUuid paymentMethodUuid,
      BigDecimal amount,
      String description,
      LocalDateTime date) {
    Expense expense =
        expenseRepository.save(
            Expense.builder()
                .family(family)
                .categoryUuid(categoryUuid)
                .userUuid(userUuid)
                .paymentMethodUuid(paymentMethodUuid)
                .amount(amount)
                .description(description)
                .date(date)
                .build());
    eventPublisher.publishEvent(
        new ExpenseCreatedEvent(
            expense.getUuid(),
            family.getUuid(),
            expense.getUserUuid(),
            expense.getAmount(),
            expense.getDate()));
    return expense.getUuid();
  }
}
