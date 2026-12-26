package com.bifos.accountbook.income.application.service;

import com.bifos.accountbook.category.application.dto.CategoryResponse;
import com.bifos.accountbook.category.application.service.CategoryService;
import com.bifos.accountbook.category.domain.entity.Category;
import com.bifos.accountbook.category.domain.repository.CategoryRepository;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.family.application.access.FamilyUuid;
import com.bifos.accountbook.family.application.access.FamilyValidationService;
import com.bifos.accountbook.family.application.access.UserUuid;
import com.bifos.accountbook.family.application.access.ValidateFamilyAccess;
import com.bifos.accountbook.family.domain.entity.Family;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.income.application.dto.CreateIncomeRequest;
import com.bifos.accountbook.income.application.dto.IncomeResponse;
import com.bifos.accountbook.income.application.dto.IncomeSearchRequest;
import com.bifos.accountbook.income.application.dto.UpdateIncomeRequest;
import com.bifos.accountbook.income.domain.entity.Income;
import com.bifos.accountbook.income.domain.repository.IncomeRepository;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.utils.BusinessTime;
import com.bifos.accountbook.shared.value.CustomUuid;
import com.bifos.accountbook.user.application.service.UserService;
import com.bifos.accountbook.user.domain.entity.User;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class IncomeService {

  private final IncomeRepository incomeRepository;
  private final CategoryRepository categoryRepository;
  private final CategoryService categoryService; // 카테고리 조회와 검증
  private final FamilyRepository familyRepository; // 가족 행 잠금
  private final UserService userService; // 사용자 조회
  private final FamilyValidationService familyValidationService;
  private final Clock clock;

  /** 수입 생성 */
  @Transactional
  public IncomeResponse createIncome(
      CustomUuid userUuid, CustomUuid familyUuid, CreateIncomeRequest request) {
    CustomUuid categoryCustomUuid = CustomUuid.from(request.getCategoryUuid());

    // 카테고리 삭제와 줄을 서도록 다른 조회보다 먼저 가족을 잠근다. 가족이 없을 때의 오류는 아래 검증이 정한다
    familyRepository.lockActiveByUuid(familyUuid);

    // 사용자 확인
    User user = userService.getUser(userUuid);

    // 권한 확인 + Family 엔티티 조회 (DB 조회 1번으로 최적화)
    var family = familyValidationService.validateAndGetFamily(userUuid, familyUuid);

    // 카테고리 확인 + 가족 소속 검증 (가족을 잠근 뒤 DB 에서 확인)
    categoryService.validateAndFindAfterFamilyLock(
        familyUuid, categoryCustomUuid, CategoryType.INCOME);

    Income income =
        Income.builder()
            .family(family)
            .categoryUuid(categoryCustomUuid)
            .userUuid(user.getUuid())
            .amount(request.getAmount())
            .description(request.getDescription())
            .date(
                request.getDate() != null
                    ? request.getDate()
                    : LocalDateTime.now(clock.withZone(BusinessTime.ZONE)))
            .build();

    income = incomeRepository.save(income);

    return IncomeResponse.fromWithoutCategory(income);
  }

  /**
   * 가족의 수입 목록 조회 (페이징 + 필터링)
   *
   * <p>QueryDSL 동적 쿼리로 필터링을 처리하며, 카테고리 정보를 포함하여 응답합니다. Repository 캐시를 활용하여 성능을 최적화합니다.
   */
  @ValidateFamilyAccess
  public Page<IncomeResponse> getFamilyIncomes(
      @UserUuid CustomUuid userUuid,
      @FamilyUuid CustomUuid familyUuid,
      IncomeSearchRequest searchRequest) {
    // 페이징 설정
    Pageable pageable =
        PageRequest.of(
            searchRequest.getPage(),
            searchRequest.getSize(),
            Sort.by(Sort.Direction.DESC, "date", "id"));

    // 카테고리 맵 생성 (Repository 캐시 활용)
    Map<String, CategoryResponse> categoryMap =
        categoryService.getFamilyCategories(userUuid, familyUuid).stream()
            .collect(Collectors.toMap(CategoryResponse::getUuid, Function.identity()));

    // 필터 조건 변환
    CustomUuid categoryUuid =
        searchRequest.getCategoryUuid() != null
            ? CustomUuid.from(searchRequest.getCategoryUuid())
            : null;

    // QueryDSL이 null 조건을 자동으로 처리하므로 단일 메서드 호출
    Page<Income> incomes =
        incomeRepository.findByFamilyUuidWithFilters(
            familyUuid,
            categoryUuid,
            searchRequest.getStartDate(),
            searchRequest.getEndDateExclusive(),
            pageable);

    // 카테고리 정보를 포함하여 응답 생성
    return incomes.map(
        income -> {
          CategoryResponse category = categoryMap.get(income.getCategoryUuid().getValue());
          return IncomeResponse.from(income, category != null ? category.toCategoryInfo() : null);
        });
  }

  /** 수입 상세 조회 */
  public IncomeResponse getIncome(
      CustomUuid userUuid, CustomUuid familyUuid, CustomUuid incomeUuid) {
    Income income =
        incomeRepository
            .findActiveByUuid(incomeUuid)
            .orElseThrow(
                () ->
                    new BusinessException(ErrorCode.INCOME_NOT_FOUND)
                        .addParameter("incomeUuid", incomeUuid.getValue()));

    // URL familyUuid와 수입의 familyUuid 일치 여부 검증 (IDOR 방지)
    if (!income.getFamilyUuid().equals(familyUuid)) {
      throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }

    // 권한 확인
    familyValidationService.validateFamilyAccess(userUuid, income.getFamilyUuid());

    return IncomeResponse.fromWithoutCategory(income);
  }

  /** 수입 수정 */
  @Transactional
  public IncomeResponse updateIncome(
      CustomUuid userUuid,
      CustomUuid familyUuid,
      CustomUuid incomeUuid,
      UpdateIncomeRequest request) {
    // 카테고리 삭제가 옮긴 값을 옛 값으로 덮어쓰지 않도록 수입을 읽기 전에 가족을 잠근다
    familyRepository.lockActiveByUuid(familyUuid);

    Income income =
        incomeRepository
            .findActiveByUuid(incomeUuid)
            .orElseThrow(
                () ->
                    new BusinessException(ErrorCode.INCOME_NOT_FOUND)
                        .addParameter("incomeUuid", incomeUuid.getValue()));

    // URL familyUuid와 수입의 familyUuid 일치 여부 검증 (IDOR 방지)
    if (!income.getFamilyUuid().equals(familyUuid)) {
      throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }

    // 권한 확인
    familyValidationService.validateFamilyAccess(userUuid, income.getFamilyUuid());

    // 카테고리 변경 검증 + 가족 소속 검증 (가족을 잠근 뒤 DB 에서 확인)
    CustomUuid categoryCustomUuid = null;
    if (request.getCategoryUuid() != null) {
      categoryCustomUuid = CustomUuid.from(request.getCategoryUuid());
      categoryService.validateAndFindAfterFamilyLock(
          income.getFamilyUuid(), categoryCustomUuid, CategoryType.INCOME);
    }

    // 수입 정보 업데이트
    income.update(
        categoryCustomUuid, request.getAmount(), request.getDescription(), request.getDate());

    return IncomeResponse.fromWithoutCategory(income);
  }

  /** 수입 삭제 (Soft Delete) */
  @Transactional
  public void deleteIncome(CustomUuid userUuid, CustomUuid familyUuid, CustomUuid incomeUuid) {
    // 겹친 수정이 삭제 전 상태를 다시 써서 지운 수입이 되살아나지 않도록 수입을 읽기 전에 가족을 잠근다
    familyRepository.lockActiveByUuid(familyUuid);

    Income income =
        incomeRepository
            .findActiveByUuid(incomeUuid)
            .orElseThrow(
                () ->
                    new BusinessException(ErrorCode.INCOME_NOT_FOUND)
                        .addParameter("incomeUuid", incomeUuid.getValue()));

    // URL familyUuid와 수입의 familyUuid 일치 여부 검증 (IDOR 방지)
    if (!income.getFamilyUuid().equals(familyUuid)) {
      throw new BusinessException(ErrorCode.ACCESS_DENIED);
    }

    // 권한 확인
    familyValidationService.validateFamilyAccess(userUuid, income.getFamilyUuid());

    income.delete();
  }

  /**
   * 반복 수입 자동 기록용 내부 경로. 호출자가 가족 행을 잠그고 활성 가족과 수입 카테고리를 확인한 트랜잭션 안에서만 부른다. 권한 검사를 하지 않으며 일반 수입으로
   * 저장한다.
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public Income createRecurringIncome(
      Family family,
      CustomUuid categoryUuid,
      CustomUuid userUuid,
      BigDecimal amount,
      String description,
      LocalDateTime date) {
    return incomeRepository.save(
        Income.builder()
            .family(family)
            .categoryUuid(categoryUuid)
            .userUuid(userUuid)
            .amount(amount)
            .description(description)
            .date(date)
            .build());
  }

  /** 특정 카테고리의 수입 이력 전체를 가족의 수입 기본 카테고리로 옮긴다. */
  @Transactional
  public void moveIncomesToDefaultCategory(CustomUuid familyUuid, CustomUuid oldCategoryUuid) {
    Category defaultCategory =
        categoryRepository
            .getDefaultCategoryByFamily(familyUuid, CategoryType.INCOME)
            .orElseThrow(() -> new BusinessException(ErrorCode.CATEGORY_NOT_FOUND));

    incomeRepository.moveIncomes(oldCategoryUuid, defaultCategory.getUuid());
  }
}
