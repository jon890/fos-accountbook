package com.bifos.accountbook.budgetitem.application.service;

import com.bifos.accountbook.budgetitem.application.dto.BudgetItemRequest;
import com.bifos.accountbook.budgetitem.application.dto.BudgetItemResponse;
import com.bifos.accountbook.budgetitem.domain.entity.BudgetItem;
import com.bifos.accountbook.budgetitem.domain.entity.BudgetItemCategory;
import com.bifos.accountbook.budgetitem.domain.repository.BudgetItemRepository;
import com.bifos.accountbook.category.application.service.CategoryService;
import com.bifos.accountbook.category.domain.value.CategoryType;
import com.bifos.accountbook.family.application.access.FamilyUuid;
import com.bifos.accountbook.family.application.access.FamilyValidationService;
import com.bifos.accountbook.family.application.access.UserUuid;
import com.bifos.accountbook.family.application.access.ValidateFamilyAccess;
import com.bifos.accountbook.family.domain.repository.FamilyRepository;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.value.CustomUuid;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 예산 항목 관리. 권한은 가족 구성원 누구나다 (backend/docs/features/budget/design.md). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BudgetItemService {

  private static final int MAX_ACTIVE_ITEMS = 10;
  private static final int MAX_NAME_LENGTH = 30;

  private final BudgetItemRepository budgetItemRepository;
  private final CategoryService categoryService;
  private final FamilyRepository familyRepository;
  private final FamilyValidationService familyValidationService;

  @ValidateFamilyAccess
  public List<BudgetItemResponse> getBudgetItems(
      @UserUuid CustomUuid userUuid, @FamilyUuid CustomUuid familyUuid) {
    List<BudgetItem> items = budgetItemRepository.findAllActiveByFamilyUuid(familyUuid);
    Map<String, List<String>> categoriesByItem = groupCategoryUuids(items);

    return items.stream()
        .map(
            item ->
                BudgetItemResponse.from(
                    item, categoriesByItem.getOrDefault(item.getUuid().getValue(), List.of())))
        .toList();
  }

  @Transactional
  public BudgetItemResponse createBudgetItem(
      CustomUuid userUuid, CustomUuid familyUuid, BudgetItemRequest request) {
    lockFamilyForMember(userUuid, familyUuid);

    if (budgetItemRepository.countActiveByFamilyUuid(familyUuid) >= MAX_ACTIVE_ITEMS) {
      throw new BusinessException(ErrorCode.BUDGET_ITEM_LIMIT_EXCEEDED);
    }

    String name = normalizeName(request.getName());
    if (budgetItemRepository.existsActiveByFamilyUuidAndName(familyUuid, name)) {
      throw new BusinessException(ErrorCode.BUDGET_ITEM_ALREADY_EXISTS).addParameter("name", name);
    }

    List<CustomUuid> categoryUuids = validateCategories(familyUuid, request.getCategoryUuids());
    validateNoConflict(categoryUuids, null);

    BudgetItem item =
        budgetItemRepository.save(
            BudgetItem.builder()
                .familyUuid(familyUuid)
                .name(name)
                .monthlyLimit(request.getMonthlyLimit())
                .build());

    saveCategories(item.getUuid(), categoryUuids);
    return BudgetItemResponse.from(item, toValues(categoryUuids));
  }

  @Transactional
  public BudgetItemResponse updateBudgetItem(
      CustomUuid userUuid,
      CustomUuid familyUuid,
      CustomUuid budgetItemUuid,
      BudgetItemRequest request) {
    lockFamilyForMember(userUuid, familyUuid);

    BudgetItem item = findActiveItem(familyUuid, budgetItemUuid);

    String name = normalizeName(request.getName());
    if (!name.equals(item.getName())
        && budgetItemRepository.existsActiveByFamilyUuidAndName(familyUuid, name)) {
      throw new BusinessException(ErrorCode.BUDGET_ITEM_ALREADY_EXISTS).addParameter("name", name);
    }

    List<CustomUuid> categoryUuids = validateCategories(familyUuid, request.getCategoryUuids());
    validateNoConflict(categoryUuids, budgetItemUuid);

    item.update(name, request.getMonthlyLimit());
    BudgetItem saved = budgetItemRepository.save(item);

    // 지우기가 먼저 DB 에 반영돼야 같은 카테고리를 다시 넣어도 유니크 키에 걸리지 않는다
    budgetItemRepository.deleteCategoriesByBudgetItemUuid(budgetItemUuid);
    saveCategories(budgetItemUuid, categoryUuids);
    return BudgetItemResponse.from(saved, toValues(categoryUuids));
  }

  @Transactional
  public void deleteBudgetItem(
      CustomUuid userUuid, CustomUuid familyUuid, CustomUuid budgetItemUuid) {
    lockFamilyForMember(userUuid, familyUuid);

    BudgetItem item = findActiveItem(familyUuid, budgetItemUuid);
    item.delete();
    budgetItemRepository.save(item);
    budgetItemRepository.deleteCategoriesByBudgetItemUuid(budgetItemUuid);
  }

  /** 카테고리가 삭제될 때 예산 항목에서 뺀다. 삭제 권한은 CategoryService.deleteCategory 가 이미 검증했다. */
  @Transactional
  public void removeCategory(CustomUuid categoryUuid) {
    budgetItemRepository.deleteCategoriesByCategoryUuid(categoryUuid);
  }

  /**
   * 가족 잠금은 트랜잭션의 첫 조회여야 카테고리나 항목 삭제의 커밋을 본다 ({@link
   * CategoryService#validateAndFindAfterFamilyLock}). 그래서 먼저 조회하는 @ValidateFamilyAccess 를 쓰지 않는다.
   */
  private void lockFamilyForMember(CustomUuid userUuid, CustomUuid familyUuid) {
    var family = familyRepository.lockActiveByUuid(familyUuid);
    familyValidationService.validateFamilyAccess(userUuid, familyUuid);
    family.orElseThrow(() -> new BusinessException(ErrorCode.FAMILY_NOT_FOUND));
  }

  /** 앞뒤 공백을 뺀 이름이 비었거나 30자를 넘으면 거부한다. */
  private String normalizeName(String rawName) {
    String name = rawName.trim();
    if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "예산 항목 이름은 공백을 뺀 1~30자여야 합니다");
    }
    return name;
  }

  private BudgetItem findActiveItem(CustomUuid familyUuid, CustomUuid budgetItemUuid) {
    return budgetItemRepository
        .findActiveByUuidAndFamilyUuid(budgetItemUuid, familyUuid)
        .orElseThrow(
            () ->
                new BusinessException(ErrorCode.BUDGET_ITEM_NOT_FOUND)
                    .addParameter("budgetItemUuid", budgetItemUuid.getValue()));
  }

  /** 중복 값을 거르고 카테고리마다 가족 소속과 지출 종류를 확인한다. */
  private List<CustomUuid> validateCategories(CustomUuid familyUuid, List<String> rawUuids) {
    Set<String> seen = new HashSet<>();
    List<CustomUuid> categoryUuids = new ArrayList<>();
    for (String raw : rawUuids) {
      if (!seen.add(raw)) {
        throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "중복된 카테고리가 있습니다");
      }
      categoryUuids.add(CustomUuid.from(raw));
    }
    for (CustomUuid categoryUuid : categoryUuids) {
      categoryService.validateAndFindAfterFamilyLock(
          familyUuid, categoryUuid, CategoryType.EXPENSE);
    }
    return categoryUuids;
  }

  /** 다른 항목에 이미 속한 카테고리가 있으면 거부한다. 수정이면 자기 항목의 기존 행은 뺀다. */
  private void validateNoConflict(List<CustomUuid> categoryUuids, CustomUuid ownBudgetItemUuid) {
    boolean conflict =
        budgetItemRepository.findCategoriesByCategoryUuids(categoryUuids).stream()
            .anyMatch(row -> !row.getBudgetItemUuid().equals(ownBudgetItemUuid));
    if (conflict) {
      throw new BusinessException(ErrorCode.BUDGET_ITEM_CATEGORY_CONFLICT);
    }
  }

  private void saveCategories(CustomUuid budgetItemUuid, List<CustomUuid> categoryUuids) {
    List<BudgetItemCategory> rows =
        categoryUuids.stream()
            .map(
                categoryUuid ->
                    BudgetItemCategory.builder()
                        .budgetItemUuid(budgetItemUuid)
                        .categoryUuid(categoryUuid)
                        .build())
            .toList();
    try {
      budgetItemRepository.saveCategories(rows);
    } catch (DataIntegrityViolationException e) {
      // 가족 잠금으로 겹치지 않지만, 유일 키에 걸리면 같은 충돌로 답한다
      throw new BusinessException(ErrorCode.BUDGET_ITEM_CATEGORY_CONFLICT);
    }
  }

  private Map<String, List<String>> groupCategoryUuids(List<BudgetItem> items) {
    Map<String, List<String>> grouped = new LinkedHashMap<>();
    budgetItemRepository
        .findCategoriesByBudgetItemUuids(items.stream().map(BudgetItem::getUuid).toList())
        .forEach(
            row ->
                grouped
                    .computeIfAbsent(row.getBudgetItemUuid().getValue(), key -> new ArrayList<>())
                    .add(row.getCategoryUuid().getValue()));
    return grouped;
  }

  private List<String> toValues(List<CustomUuid> uuids) {
    return uuids.stream().map(CustomUuid::getValue).toList();
  }
}
