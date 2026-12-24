package com.bifos.accountbook.recurring.presentation.controller;

import com.bifos.accountbook.expense.application.dto.ExpenseResponse;
import com.bifos.accountbook.recurring.application.dto.RecurringExpenseDto;
import com.bifos.accountbook.recurring.application.service.RecurringExpenseService;
import com.bifos.accountbook.recurring.presentation.dto.ConfirmRecurringExpenseRequest;
import com.bifos.accountbook.recurring.presentation.dto.CreateRecurringExpenseRequest;
import com.bifos.accountbook.recurring.presentation.dto.GetRecurringExpensesResponse;
import com.bifos.accountbook.recurring.presentation.dto.RecurringExpenseResponse;
import com.bifos.accountbook.recurring.presentation.dto.UpdateRecurringExpenseRequest;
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
import java.math.BigDecimal;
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

@Tag(name = "반복 지출 (Recurring Expense)", description = "반복 지출 관리 API")
@RestController
@RequestMapping("/api/v1/families/{familyUuid}/recurring-expenses")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
public class RecurringExpenseController {

  private static final DateTimeFormatter MONTH_FORMAT = DateTimeFormatter.ofPattern("uuuu-MM");

  private final RecurringExpenseService recurringExpenseService;

  @Operation(summary = "반복 지출 등록", description = "가족의 반복 지출을 등록합니다. 저장 다음 날부터 적용합니다.")
  @ApiResponse(responseCode = "201", description = "등록 성공")
  @ApiResponse(responseCode = "403", description = "접근 권한 없음")
  @PostMapping
  public ResponseEntity<ApiSuccessResponse<RecurringExpenseResponse>> createRecurringExpense(
      @LoginUser LoginUserDto loginUser,
      @Parameter(description = "가족 UUID") @PathVariable CustomUuid familyUuid,
      @Valid @RequestBody CreateRecurringExpenseRequest request) {

    RecurringExpenseDto.Create createDto =
        RecurringExpenseDto.Create.builder()
            .categoryUuid(request.getCategoryUuid())
            .name(request.getName())
            .amount(request.getAmount())
            .dayOfMonth(request.getDayOfMonth())
            .lastDay(request.getLastDay())
            .payMonths(request.getPayMonths())
            .recordMode(request.getRecordMode())
            .build();

    RecurringExpenseDto.Response serviceResponse =
        recurringExpenseService.create(loginUser.userUuid(), familyUuid, createDto);

    return ResponseEntity.status(HttpStatus.CREATED)
        .body(
            ApiSuccessResponse.of(
                "반복 지출이 등록되었습니다", RecurringExpenseResponse.from(serviceResponse)));
  }

  @Operation(summary = "반복 지출 목록 조회", description = "조회 월의 상태와 합계, 오늘 확인을 기다리는 예정 건을 함께 조회합니다.")
  @ApiResponse(responseCode = "200", description = "조회 성공")
  @GetMapping
  public ResponseEntity<ApiSuccessResponse<GetRecurringExpensesResponse>> getRecurringExpenses(
      @LoginUser LoginUserDto loginUser,
      @PathVariable CustomUuid familyUuid,
      @Parameter(description = "조회 월 (YYYY-MM), 기본값은 한국 시간 이번 달") @RequestParam(required = false)
          String month) {

    RecurringExpenseDto.Overview overview =
        recurringExpenseService.getOverview(loginUser.userUuid(), familyUuid, parseMonth(month));

    return ResponseEntity.ok(ApiSuccessResponse.of(GetRecurringExpensesResponse.from(overview)));
  }

  @Operation(summary = "반복 지출 월간 총액 조회", description = "조회 월에 내는 활성 반복 지출의 설정 금액 합계를 조회합니다.")
  @ApiResponse(responseCode = "200", description = "조회 성공")
  @GetMapping("/monthly-total")
  public ResponseEntity<ApiSuccessResponse<BigDecimal>> getMonthlyTotal(
      @LoginUser LoginUserDto loginUser,
      @PathVariable CustomUuid familyUuid,
      @Parameter(description = "조회 월 (YYYY-MM), 기본값은 한국 시간 이번 달") @RequestParam(required = false)
          String month) {

    BigDecimal totalMonthlyAmount =
        recurringExpenseService.getMonthlyTotal(
            loginUser.userUuid(), familyUuid, parseMonth(month));

    return ResponseEntity.ok(ApiSuccessResponse.of(totalMonthlyAmount));
  }

  @Operation(
      summary = "반복 지출 수정",
      description = "보낸 필드만 바꿉니다. 납부하는 달, 날짜, 기록 방식이 바뀌면 다음 날부터 적용합니다.")
  @ApiResponse(responseCode = "200", description = "수정 성공")
  @ApiResponse(responseCode = "403", description = "접근 권한 없음")
  @ApiResponse(responseCode = "404", description = "반복 지출을 찾을 수 없음")
  @PutMapping("/{uuid}")
  public ResponseEntity<ApiSuccessResponse<RecurringExpenseResponse>> updateRecurringExpense(
      @LoginUser LoginUserDto loginUser,
      @PathVariable CustomUuid familyUuid,
      @PathVariable CustomUuid uuid,
      @Valid @RequestBody UpdateRecurringExpenseRequest request) {

    RecurringExpenseDto.Update updateDto =
        RecurringExpenseDto.Update.builder()
            .categoryUuid(request.getCategoryUuid())
            .name(request.getName())
            .amount(request.getAmount())
            .dayOfMonth(request.getDayOfMonth())
            .lastDay(request.getLastDay())
            .payMonths(request.getPayMonths())
            .recordMode(request.getRecordMode())
            .build();

    RecurringExpenseDto.Response serviceResponse =
        recurringExpenseService.update(loginUser.userUuid(), familyUuid, uuid, updateDto);

    return ResponseEntity.ok(
        ApiSuccessResponse.of("반복 지출이 수정되었습니다", RecurringExpenseResponse.from(serviceResponse)));
  }

  @Operation(summary = "반복 지출 확인", description = "확인을 기다리는 예정 건을 고정지출로 기록합니다.")
  @ApiResponse(responseCode = "201", description = "기록 성공")
  @ApiResponse(responseCode = "400", description = "확인 대기가 아니거나 날짜가 범위를 벗어남")
  @ApiResponse(responseCode = "404", description = "반복 지출을 찾을 수 없음")
  @ApiResponse(responseCode = "409", description = "이미 기록한 달")
  @PostMapping("/{uuid}/confirm")
  public ResponseEntity<ApiSuccessResponse<ExpenseResponse>> confirmRecurringExpense(
      @LoginUser LoginUserDto loginUser,
      @PathVariable CustomUuid familyUuid,
      @PathVariable CustomUuid uuid,
      @Valid @RequestBody ConfirmRecurringExpenseRequest request) {

    ExpenseResponse response =
        recurringExpenseService.confirm(
            loginUser.userUuid(),
            familyUuid,
            uuid,
            new RecurringExpenseDto.Confirm(
                parseMonth(request.getYearMonth()), request.getAmount(), request.getDate()));

    return ResponseEntity.status(HttpStatus.CREATED)
        .body(ApiSuccessResponse.of("반복 지출을 확인해 기록했습니다", response));
  }

  @Operation(summary = "반복 지출 삭제", description = "반복 지출을 종료(삭제) 처리합니다.")
  @ApiResponse(responseCode = "200", description = "삭제 성공")
  @ApiResponse(responseCode = "403", description = "접근 권한 없음")
  @ApiResponse(responseCode = "404", description = "반복 지출을 찾을 수 없음")
  @DeleteMapping("/{uuid}")
  public ResponseEntity<ApiSuccessResponse<Void>> deleteRecurringExpense(
      @LoginUser LoginUserDto loginUser,
      @PathVariable CustomUuid familyUuid,
      @PathVariable CustomUuid uuid) {

    recurringExpenseService.delete(loginUser.userUuid(), familyUuid, uuid);

    return ResponseEntity.ok(ApiSuccessResponse.of("삭제되었습니다.", null));
  }

  private static YearMonth parseMonth(String month) {
    if (month == null) {
      return null;
    }
    try {
      return YearMonth.parse(month, MONTH_FORMAT);
    } catch (DateTimeParseException error) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "달은 YYYY-MM 형식이어야 합니다");
    }
  }
}
