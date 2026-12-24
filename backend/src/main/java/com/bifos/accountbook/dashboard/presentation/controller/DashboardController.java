package com.bifos.accountbook.dashboard.presentation.controller;

import com.bifos.accountbook.dashboard.application.dto.BudgetSummaryResponse;
import com.bifos.accountbook.dashboard.application.dto.BudgetTotalAsOfResponse;
import com.bifos.accountbook.dashboard.application.dto.CategoryBreakdownResponse;
import com.bifos.accountbook.dashboard.application.dto.DailyStatsResponse;
import com.bifos.accountbook.dashboard.application.dto.MonthlyStatsResponse;
import com.bifos.accountbook.dashboard.application.dto.MonthlyTrendResponse;
import com.bifos.accountbook.dashboard.application.service.DashboardService;
import com.bifos.accountbook.expense.application.dto.CategoryExpenseSummaryResponse;
import com.bifos.accountbook.expense.application.dto.ExpenseSummarySearchRequest;
import com.bifos.accountbook.shared.auth.LoginUser;
import com.bifos.accountbook.shared.auth.LoginUserDto;
import com.bifos.accountbook.shared.dto.ApiSuccessResponse;
import com.bifos.accountbook.shared.exception.BusinessException;
import com.bifos.accountbook.shared.exception.ErrorCode;
import com.bifos.accountbook.shared.utils.BusinessTime;
import com.bifos.accountbook.shared.value.CustomUuid;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoField;
import java.time.temporal.Temporal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "대시보드 (Dashboard)", description = "지출 통계 및 대시보드 API")
@Slf4j
@RestController
@RequestMapping("/api/v1/families/{familyUuid}/dashboard")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
public class DashboardController {

  /** 조회는 다음 달 1일까지 DB 에 보낸다. DATETIME 은 9999년까지라 9999-12 는 조회할 수 없다. */
  private static final YearMonth MIN_QUERY_MONTH = YearMonth.of(1, 1);

  private static final YearMonth MAX_QUERY_MONTH = YearMonth.of(9999, 11);

  private final DashboardService dashboardService;
  private final Clock clock;

  @Operation(summary = "카테고리별 지출 요약", description = "가족의 카테고리별 지출 요약을 조회합니다.")
  @ApiResponse(responseCode = "200", description = "조회 성공")
  @GetMapping("/expenses/by-category")
  public ResponseEntity<ApiSuccessResponse<CategoryExpenseSummaryResponse>>
      getCategoryExpenseSummary(
          @LoginUser LoginUserDto loginUser,
          @Parameter(description = "가족 UUID") @PathVariable CustomUuid familyUuid,
          @RequestParam(required = false) String startDate,
          @RequestParam(required = false) String endDate,
          @RequestParam(required = false) String categoryUuid) {

    ExpenseSummarySearchRequest searchRequest =
        ExpenseSummarySearchRequest.withDefaults(startDate, endDate, categoryUuid);
    validateYear("startDate", searchRequest.getStartDate());
    validateYear("endDate", searchRequest.getEndDate());

    CategoryExpenseSummaryResponse response =
        dashboardService.getCategoryExpenseSummary(loginUser.userUuid(), familyUuid, searchRequest);

    return ResponseEntity.ok(ApiSuccessResponse.of(response));
  }

  @Operation(summary = "월별 통계 조회", description = "가족의 월별 통계를 조회합니다.")
  @ApiResponse(responseCode = "200", description = "조회 성공")
  @GetMapping("/stats/monthly")
  public ResponseEntity<ApiSuccessResponse<MonthlyStatsResponse>> getMonthlyStats(
      @LoginUser LoginUserDto loginUser,
      @Parameter(description = "가족 UUID") @PathVariable CustomUuid familyUuid,
      @RequestParam(required = false) Integer year,
      @RequestParam(required = false) Integer month) {

    // 기본값: 현재 연도/월
    LocalDate now = LocalDate.now(clock.withZone(BusinessTime.ZONE));
    int targetYear = year != null ? year : now.getYear();
    int targetMonth = month != null ? month : now.getMonthValue();

    MonthlyStatsResponse response =
        dashboardService.getMonthlyStats(loginUser.userUuid(), familyUuid, targetYear, targetMonth);

    return ResponseEntity.ok(ApiSuccessResponse.of(response));
  }

  @Operation(summary = "월별 트렌드 조회", description = "가족의 월별 지출 트렌드를 조회합니다.")
  @ApiResponse(responseCode = "200", description = "조회 성공")
  @GetMapping("/stats/monthly-trend")
  public ResponseEntity<ApiSuccessResponse<MonthlyTrendResponse>> getMonthlyTrend(
      @LoginUser LoginUserDto loginUser,
      @Parameter(description = "가족 UUID") @PathVariable CustomUuid familyUuid,
      @RequestParam String from,
      @RequestParam String to) {

    YearMonth fromYearMonth;
    YearMonth toYearMonth;
    try {
      fromYearMonth = YearMonth.parse(from);
      toYearMonth = YearMonth.parse(to);
    } catch (DateTimeParseException e) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE);
    }

    if (fromYearMonth.isAfter(toYearMonth)) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE);
    }
    validateQueryMonth(fromYearMonth);
    validateQueryMonth(toYearMonth);

    MonthlyTrendResponse response =
        dashboardService.getMonthlyTrend(
            loginUser.userUuid(), familyUuid, fromYearMonth, toYearMonth);

    return ResponseEntity.ok(ApiSuccessResponse.of(response));
  }

  @Operation(summary = "카테고리 분류 통계", description = "가족의 월별 카테고리 분류 통계를 조회합니다.")
  @ApiResponse(responseCode = "200", description = "조회 성공")
  @GetMapping("/stats/category-breakdown")
  public ResponseEntity<ApiSuccessResponse<CategoryBreakdownResponse>> getCategoryBreakdown(
      @LoginUser LoginUserDto loginUser,
      @Parameter(description = "가족 UUID") @PathVariable CustomUuid familyUuid,
      @RequestParam Integer year,
      @RequestParam Integer month,
      @RequestParam(defaultValue = "false") boolean compareWithPrev) {

    validateQueryMonth(year, month);
    CategoryBreakdownResponse response =
        dashboardService.getCategoryBreakdown(
            loginUser.userUuid(), familyUuid, year, month, compareWithPrev);

    return ResponseEntity.ok(ApiSuccessResponse.of(response));
  }

  @Operation(
      summary = "예산 요약 조회",
      description = "생활비와 예산 항목별로 해당 월에 쓴 금액과 한도를 조회합니다. year 와 month 는 필수입니다.")
  @ApiResponse(responseCode = "200", description = "조회 성공")
  @ApiResponse(responseCode = "400", description = "year 또는 month 누락")
  @GetMapping("/budget-summary")
  public ResponseEntity<ApiSuccessResponse<BudgetSummaryResponse>> getBudgetSummary(
      @LoginUser LoginUserDto loginUser,
      @Parameter(description = "가족 UUID") @PathVariable CustomUuid familyUuid,
      @RequestParam Integer year,
      @RequestParam Integer month) {

    if (month < 1 || month > 12) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE);
    }

    BudgetSummaryResponse response =
        dashboardService.getBudgetSummary(loginUser.userUuid(), familyUuid, year, month);

    return ResponseEntity.ok(ApiSuccessResponse.of(response));
  }

  @Operation(summary = "일별 통계 조회", description = "가족의 일별 통계를 조회합니다.")
  @ApiResponse(responseCode = "200", description = "조회 성공")
  @GetMapping("/daily-stats")
  public ResponseEntity<ApiSuccessResponse<DailyStatsResponse>> getDailyStats(
      @LoginUser LoginUserDto loginUser,
      @Parameter(description = "가족 UUID") @PathVariable CustomUuid familyUuid,
      @RequestParam Integer year,
      @RequestParam Integer month) {

    DailyStatsResponse response =
        dashboardService.getDailyStats(loginUser.userUuid(), familyUuid, year, month);

    return ResponseEntity.ok(ApiSuccessResponse.of(response));
  }

  @Operation(
      summary = "시각 당시 예산 합계 조회",
      description =
          "기준 시각 당시의 상태로 한 달의 예산 대상 지출 합계를 조회합니다. at 은 오프셋이 붙은 ISO 8601 이며 끝의 [지역] 표기는 받습니다."
              + " at 을 비우면 서버의 지금 시각을, month(YYYY-MM)를 비우면 기준 시각의 한국 날짜가 속한 달을 씁니다."
              + " 그 시각의 상태를 되짚을 수 없으면 tracked 가 false 이고 total 이 null 입니다.")
  @ApiResponse(responseCode = "200", description = "조회 성공")
  @ApiResponse(responseCode = "400", description = "month 형식 오류, 오프셋 없는 at, 미래의 at")
  @GetMapping("/budget-total-as-of")
  public ResponseEntity<ApiSuccessResponse<BudgetTotalAsOfResponse>> getBudgetTotalAsOf(
      @LoginUser LoginUserDto loginUser,
      @Parameter(description = "가족 UUID") @PathVariable CustomUuid familyUuid,
      @Parameter(description = "대상 달 (YYYY-MM)") @RequestParam(required = false) String month,
      @Parameter(description = "기준 시각 (오프셋이 붙은 ISO 8601)") @RequestParam(required = false)
          String at) {
    BudgetTotalAsOfResponse response =
        dashboardService.getBudgetTotalAsOf(
            loginUser.userUuid(), familyUuid, parseMonth(month), parseAt(at));
    return ResponseEntity.ok(ApiSuccessResponse.of(response));
  }

  private static YearMonth parseMonth(String month) {
    if (month == null) {
      return null;
    }
    YearMonth yearMonth;
    try {
      yearMonth = YearMonth.parse(month);
    } catch (DateTimeParseException e) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "month 는 YYYY-MM 형식이어야 합니다");
    }
    validateQueryMonth(yearMonth);
    return yearMonth;
  }

  private static void validateQueryMonth(int year, int month) {
    if (month < 1 || month > 12) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "month 는 1~12 사이여야 합니다");
    }
    if (year < MIN_QUERY_MONTH.getYear() || year > MAX_QUERY_MONTH.getYear()) {
      throw outOfRangeMonth();
    }
    validateQueryMonth(YearMonth.of(year, month));
  }

  private static void validateQueryMonth(YearMonth month) {
    if (month.isBefore(MIN_QUERY_MONTH) || month.isAfter(MAX_QUERY_MONTH)) {
      throw outOfRangeMonth();
    }
  }

  private static BusinessException outOfRangeMonth() {
    return new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "조회 월은 0001-01부터 9999-11까지여야 합니다");
  }

  private static void validateYear(String parameter, Temporal value) {
    if (value == null) {
      return;
    }
    int year = value.get(ChronoField.YEAR);
    if (year < 1 || year > 9999) {
      throw new BusinessException(
          ErrorCode.INVALID_INPUT_VALUE, parameter + " 의 연도는 1~9999 사이여야 합니다");
    }
  }

  /** 오프셋이 없는 값은 거절한다. 끝의 [Asia/Seoul] 같은 지역 표기는 받고 오프셋으로 읽는다. */
  private static OffsetDateTime parseAt(String at) {
    if (at == null) {
      return null;
    }
    OffsetDateTime parsed;
    try {
      parsed = ZonedDateTime.parse(at, DateTimeFormatter.ISO_ZONED_DATE_TIME).toOffsetDateTime();
    } catch (DateTimeParseException e) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "at 은 오프셋이 붙은 ISO 8601 시각이어야 합니다");
    }
    validateYear("at", parsed);
    return parsed;
  }
}
