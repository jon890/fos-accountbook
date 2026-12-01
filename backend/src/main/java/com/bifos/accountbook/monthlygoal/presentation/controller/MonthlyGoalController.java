package com.bifos.accountbook.monthlygoal.presentation.controller;

import com.bifos.accountbook.monthlygoal.application.dto.MonthlyGoalProgressResponse;
import com.bifos.accountbook.monthlygoal.application.dto.MonthlyGoalResponse;
import com.bifos.accountbook.monthlygoal.application.dto.ReplaceMonthlyGoalRequest;
import com.bifos.accountbook.monthlygoal.application.service.MonthlyGoalService;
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
import java.time.format.DateTimeParseException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "월 목표 (MonthlyGoal)", description = "가족의 카테고리별 월 절감 목표 API")
@RestController
@RequestMapping("/api/v1/families/{familyUuid}/monthly-goals/{month}")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
public class MonthlyGoalController {

  private final MonthlyGoalService monthlyGoalService;

  @Operation(
      summary = "월 목표 조회",
      description = "한 달 목표를 조회합니다. 저장한 적이 없으면 버전 0 과 빈 항목을 돌려줍니다. month 는 YYYY-MM 입니다.")
  @ApiResponse(responseCode = "200", description = "조회 성공")
  @GetMapping
  public ResponseEntity<ApiSuccessResponse<MonthlyGoalResponse>> getMonthlyGoal(
      @LoginUser LoginUserDto loginUser,
      @Parameter(description = "가족 UUID") @PathVariable CustomUuid familyUuid,
      @Parameter(description = "달 (YYYY-MM)") @PathVariable String month) {
    return ResponseEntity.ok(
        ApiSuccessResponse.of(
            monthlyGoalService.getMonthlyGoal(
                loginUser.userUuid(), familyUuid, parseMonth(month))));
  }

  @Operation(
      summary = "월 목표 통째로 바꾸기",
      description =
          "한 달 목표를 통째로 바꿉니다. expectedVersion 은 바꾸기 전에 읽은 버전입니다. 빈 items 는 그 달 목표를 모두 없앱니다."
              + " 한국 시간 이번 달과 다음 달만 바꿀 수 있습니다.")
  @ApiResponse(responseCode = "200", description = "저장 성공. 바꾼 뒤의 목표")
  @ApiResponse(responseCode = "400", description = "입력 오류, 바꿀 수 없는 달(MG002), 예산 제외 카테고리(MG003)")
  @ApiResponse(responseCode = "409", description = "그 사이 목표가 바뀜(MG001). data 에 지금 목표")
  @PutMapping
  public ResponseEntity<ApiSuccessResponse<MonthlyGoalResponse>> replaceMonthlyGoal(
      @LoginUser LoginUserDto loginUser,
      @Parameter(description = "가족 UUID") @PathVariable CustomUuid familyUuid,
      @Parameter(description = "달 (YYYY-MM)") @PathVariable String month,
      @Valid @RequestBody ReplaceMonthlyGoalRequest request) {
    MonthlyGoalResponse response =
        monthlyGoalService.replaceMonthlyGoal(
            loginUser.userUuid(), familyUuid, parseMonth(month), request);
    return ResponseEntity.ok(ApiSuccessResponse.of("월 목표가 저장되었습니다", response));
  }

  @Operation(
      summary = "목표 대비 진행 조회",
      description =
          "카테고리마다 목표, 예산 대상 지출 합, 남은 금액, 넘은 금액, 비율(올림), 80% 초과와 100% 초과 여부를 조회합니다. 지난 달도 읽습니다.")
  @ApiResponse(responseCode = "200", description = "조회 성공. 목표가 없는 달은 빈 items")
  @GetMapping("/progress")
  public ResponseEntity<ApiSuccessResponse<MonthlyGoalProgressResponse>> getProgress(
      @LoginUser LoginUserDto loginUser,
      @Parameter(description = "가족 UUID") @PathVariable CustomUuid familyUuid,
      @Parameter(description = "달 (YYYY-MM)") @PathVariable String month) {
    return ResponseEntity.ok(
        ApiSuccessResponse.of(
            monthlyGoalService.getProgress(loginUser.userUuid(), familyUuid, parseMonth(month))));
  }

  static YearMonth parseMonth(String month) {
    try {
      return YearMonth.parse(month);
    } catch (DateTimeParseException e) {
      throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "month 는 YYYY-MM 형식이어야 합니다");
    }
  }
}
