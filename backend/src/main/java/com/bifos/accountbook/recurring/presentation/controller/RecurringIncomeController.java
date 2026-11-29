package com.bifos.accountbook.recurring.presentation.controller;

import com.bifos.accountbook.recurring.application.service.RecurringIncomeService;
import com.bifos.accountbook.recurring.application.service.RecurringIncomeService.Settings;
import com.bifos.accountbook.recurring.presentation.dto.CreateRecurringIncomeRequest;
import com.bifos.accountbook.recurring.presentation.dto.GetRecurringIncomesResponse;
import com.bifos.accountbook.recurring.presentation.dto.RecurringIncomeResponse;
import com.bifos.accountbook.recurring.presentation.dto.UpdateRecurringIncomeRequest;
import com.bifos.accountbook.shared.auth.LoginUser;
import com.bifos.accountbook.shared.auth.LoginUserDto;
import com.bifos.accountbook.shared.dto.ApiSuccessResponse;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.value.CustomUuid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "반복 수입 (Recurring Income)", description = "반복 수입 설정 관리 API")
@RestController
@RequestMapping("/api/v1/families/{familyUuid}/recurring-incomes")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
public class RecurringIncomeController {

  private static final DateTimeFormatter MONTH_FORMAT = DateTimeFormatter.ofPattern("uuuu-MM");

  private final RecurringIncomeService recurringIncomeService;

  @Operation(summary = "반복 수입 등록", description = "저장 다음 날부터 자동 기록을 적용합니다.")
  @ApiResponse(responseCode = "201", description = "등록 성공")
  @ApiResponse(responseCode = "403", description = "접근 권한 없음")
  @PostMapping
  public ResponseEntity<ApiSuccessResponse<RecurringIncomeResponse>> create(
      @LoginUser LoginUserDto loginUser,
      @Parameter(description = "가족 UUID") @PathVariable CustomUuid familyUuid,
      @Valid @RequestBody CreateRecurringIncomeRequest request) {
    var info =
        recurringIncomeService.create(
            loginUser.userUuid(),
            familyUuid,
            new Settings(
                CustomUuid.from(request.getCategoryUuid()),
                request.getName(),
                request.getAmount(),
                request.getSchedule().toSchedule()));
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(ApiSuccessResponse.of("반복 수입이 등록되었습니다", RecurringIncomeResponse.from(info)));
  }

  @Operation(summary = "반복 수입 목록 조회", description = "활성 설정과 조회 월의 자동 기록 여부를 조회합니다.")
  @ApiResponse(responseCode = "200", description = "조회 성공")
  @GetMapping
  public ResponseEntity<ApiSuccessResponse<GetRecurringIncomesResponse>> getAll(
      @LoginUser LoginUserDto loginUser,
      @PathVariable CustomUuid familyUuid,
      @Parameter(description = "조회 월 (YYYY-MM), 기본값은 한국 시간 이번 달") @RequestParam(required = false)
          String month) {
    var items =
        recurringIncomeService.getAll(loginUser.userUuid(), familyUuid, parseMonth(month)).stream()
            .map(RecurringIncomeResponse::from)
            .toList();
    return ResponseEntity.ok(
        ApiSuccessResponse.of(GetRecurringIncomesResponse.builder().items(items).build()));
  }

  @Operation(summary = "반복 수입 수정", description = "보낸 필드만 바꿉니다. 일정이 바뀌면 다음 날부터 새 일정을 적용합니다.")
  @ApiResponse(responseCode = "200", description = "수정 성공")
  @ApiResponse(responseCode = "404", description = "반복 수입을 찾을 수 없음")
  @PutMapping("/{uuid}")
  public ResponseEntity<ApiSuccessResponse<RecurringIncomeResponse>> update(
      @LoginUser LoginUserDto loginUser,
      @PathVariable CustomUuid familyUuid,
      @PathVariable CustomUuid uuid,
      @Valid @RequestBody UpdateRecurringIncomeRequest request) {
    var info =
        recurringIncomeService.update(
            loginUser.userUuid(),
            familyUuid,
            uuid,
            new Settings(
                request.getCategoryUuid() != null
                    ? CustomUuid.from(request.getCategoryUuid())
                    : null,
                request.getName(),
                request.getAmount(),
                request.getSchedule() != null ? request.getSchedule().toSchedule() : null));
    return ResponseEntity.ok(
        ApiSuccessResponse.of("반복 수입이 수정되었습니다", RecurringIncomeResponse.from(info)));
  }

  @Operation(summary = "반복 수입 종료", description = "이후 자동 기록을 멈추고 이미 기록된 수입은 유지합니다.")
  @ApiResponse(responseCode = "200", description = "종료 성공")
  @ApiResponse(responseCode = "404", description = "반복 수입을 찾을 수 없음")
  @DeleteMapping("/{uuid}")
  public ResponseEntity<ApiSuccessResponse<Void>> end(
      @LoginUser LoginUserDto loginUser,
      @PathVariable CustomUuid familyUuid,
      @PathVariable CustomUuid uuid) {
    recurringIncomeService.end(loginUser.userUuid(), familyUuid, uuid);
    return ResponseEntity.ok(ApiSuccessResponse.of("반복 수입이 종료되었습니다", null));
  }

  private static YearMonth parseMonth(String month) {
    if (month == null) {
      return null;
    }
    try {
      return YearMonth.parse(month, MONTH_FORMAT);
    } catch (DateTimeParseException error) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "조회 월은 YYYY-MM 형식이어야 합니다");
    }
  }
}
